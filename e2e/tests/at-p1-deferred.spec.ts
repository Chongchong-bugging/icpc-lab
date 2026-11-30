import { test } from "@playwright/test";

// 说明：以下验收点在本批（B7）没有可驱动的页面或属于 P1 范围，保留用例占位，
// 待对应页面/工作包交付后启用。所有跳过原因同步写入 docs/plan/AT-MATRIX.md。

test("AT-05 请假/换班审批（P1 WP-17 之外的训练请假流程）", async () => {
  test.skip(true, "P1 范围：请假流程尚未立项（AT-MATRIX 标注 P1）");
});

test("AT-09 直播与录屏链路（范围外/待确认）", async () => {
  test.skip(true, "直播录屏链路未纳入首期范围（Q-B6-02 备案待确认）");
});

test("TECH-13 附件上传与签名下载鉴权", async () => {
  test.skip(true, "服务端已由 FileTest 覆盖；前端暂无附件页（Q-B7-05）；AT-13 算法目录/题目已由 at-13-category-problem.spec.ts 覆盖");
});

test("AT-14 阶段目标与学期复盘（P1）", async () => {
  test.skip(true, "P1 范围：阶段目标与复盘页面未交付");
});