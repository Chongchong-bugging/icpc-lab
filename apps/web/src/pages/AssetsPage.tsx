import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";

type Term = { id: string; code: string; name: string };
type Asset = {
  id: string;
  code: string;
  name: string;
  category: string;
  status: string;
  holderName: string | null;
  departmentName: string | null;
  acquiredOn: string | null;
  value: number | null;
  note: string | null;
};
type Inventory = {
  id: string;
  termCode: string;
  name: string;
  status: string;
  startedOn: string | null;
  closedOn: string | null;
  lines: number;
  issues: number;
};

const CATEGORIES = ["EQUIPMENT", "FURNITURE", "BOOK", "CONSUMABLE", "OTHER"] as const;
const STATUS = ["IN_USE", "IDLE", "REPAIR", "RETIRED"] as const;

export function AssetsPage() {
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [assets, setAssets] = useState<Asset[]>([]);
  const [inventories, setInventories] = useState<Inventory[]>([]);
  const [form, setForm] = useState({ code: "", name: "", category: "EQUIPMENT", status: "IDLE" });
  const [inventoryName, setInventoryName] = useState("");
  const [lineAssetId, setLineAssetId] = useState("");
  const [lineState, setLineState] = useState("PRESENT");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async (nextTermId: string) => {
    try {
      const rows = await api<Asset[]>("/api/v1/assets");
      setAssets(rows);
      if (nextTermId) {
        setInventories(await api<Inventory[]>(`/api/v1/assets/inventories?termId=${nextTermId}`));
      }
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  }, []);

  useEffect(() => {
    api<Term[]>("/api/v1/org/terms")
      .then((rows) => {
        setTerms(rows);
        if (rows.length > 0) {
          setTermId(rows[0].id);
          void load(rows[0].id);
        }
      })
      .catch((caught: unknown) => setError(errorText(caught)));
  }, [load]);

  const createAsset = async () => {
    try {
      await api<Asset>("/api/v1/assets", {
        method: "POST",
        body: JSON.stringify({
          code: form.code,
          name: form.name,
          category: form.category,
          status: form.status,
        }),
      });
      setMessage("资产已登记。");
      setForm({ ...form, code: "", name: "" });
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const openInventory = async () => {
    try {
      await api<Inventory>("/api/v1/assets/inventories", {
        method: "POST",
        body: JSON.stringify({ termId, name: inventoryName }),
      });
      setMessage("盘点单已开启。");
      setInventoryName("");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const recordLine = async (inventoryId: string) => {
    try {
      await api<Inventory>(`/api/v1/assets/inventories/${inventoryId}/lines`, {
        method: "POST",
        body: JSON.stringify({ assetId: lineAssetId, state: lineState }),
      });
      setMessage(lineState === "MISSING" ? "已登记盘亏，资产置为退役。" : "盘点结果已登记。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const closeInventory = async (inventoryId: string) => {
    try {
      await api<Inventory>(`/api/v1/assets/inventories/${inventoryId}/close`, { method: "POST" });
      setMessage("盘点已关闭。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">FR-32 资产</p>
          <h2>资产台账与盘点</h2>
        </div>
        <label className="field">
          学期
          <select
            value={termId}
            onChange={(event) => {
              setTermId(event.target.value);
              void load(event.target.value);
            }}
          >
            {terms.map((term) => (
              <option key={term.id} value={term.id}>
                {term.code} {term.name}
              </option>
            ))}
          </select>
        </label>
      </header>

      <article className="card">
        <h3>登记资产</h3>
        <label className="field">
          编号
          <input value={form.code} onChange={(event) => setForm({ ...form, code: event.target.value })} />
        </label>
        <label className="field">
          名称
          <input value={form.name} onChange={(event) => setForm({ ...form, name: event.target.value })} />
        </label>
        <label className="field">
          分类
          <select value={form.category} onChange={(event) => setForm({ ...form, category: event.target.value })}>
            {CATEGORIES.map((row) => (
              <option key={row} value={row}>
                {row}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          状态
          <select value={form.status} onChange={(event) => setForm({ ...form, status: event.target.value })}>
            {STATUS.map((row) => (
              <option key={row} value={row}>
                {row}
              </option>
            ))}
          </select>
        </label>
        <button className="primary" onClick={createAsset} disabled={!form.code.trim() || !form.name.trim()}>
          登记
        </button>
      </article>

      <article className="card">
        <h3>资产清单</h3>
        <table>
          <thead>
            <tr>
              <th>编号</th>
              <th>名称</th>
              <th>分类</th>
              <th>状态</th>
              <th>保管人</th>
              <th>价值</th>
            </tr>
          </thead>
          <tbody>
            {assets.map((asset) => (
              <tr key={asset.id}>
                <td>{asset.code}</td>
                <td>{asset.name}</td>
                <td>{asset.category}</td>
                <td>{asset.status}</td>
                <td>{asset.holderName ?? "—"}</td>
                <td>{asset.value ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </article>

      <article className="card">
        <h3>盘点</h3>
        <label className="field">
          盘点名称
          <input value={inventoryName} onChange={(event) => setInventoryName(event.target.value)} placeholder="如：期末盘点" />
        </label>
        <button className="primary" onClick={openInventory} disabled={!termId || !inventoryName.trim()}>
          开启盘点
        </button>
        <label className="field">
          资产
          <select value={lineAssetId} onChange={(event) => setLineAssetId(event.target.value)}>
            <option value="">选择资产</option>
            {assets.map((asset) => (
              <option key={asset.id} value={asset.id}>
                {asset.code} {asset.name}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          结果
          <select value={lineState} onChange={(event) => setLineState(event.target.value)}>
            <option value="PRESENT">在库</option>
            <option value="MISSING">盘亏</option>
            <option value="DAMAGED">损坏</option>
          </select>
        </label>
        <table>
          <thead>
            <tr>
              <th>盘点</th>
              <th>状态</th>
              <th>条目</th>
              <th>异常</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {inventories.map((row) => (
              <tr key={row.id}>
                <td>{row.name}</td>
                <td>{row.status}</td>
                <td>{row.lines}</td>
                <td>{row.issues}</td>
                <td>
                  {row.status === "OPEN" && (
                    <>
                      <button className="ghost" onClick={() => recordLine(row.id)} disabled={!lineAssetId}>
                        登记结果
                      </button>
                      <button className="ghost" onClick={() => closeInventory(row.id)}>
                        关闭
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </article>

      {message && <p className="status ok">{message}</p>}
      {error && <p className="error">{error}</p>}
    </section>
  );
}