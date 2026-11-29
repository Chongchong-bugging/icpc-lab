import { useEffect, useState } from "react";
import { useAuth } from "./auth";
import { NAV_ITEMS, Shell, type RouteKey } from "./components/Shell";
import { ApplicationsPage } from "./pages/ApplicationsPage";
import { AttendancePage } from "./pages/AttendancePage";
import { ApprovalsPage } from "./pages/ApprovalsPage";
import { HomePage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { ModulePlaceholder } from "./pages/ModulePlaceholder";
import { NotificationsPage } from "./pages/NotificationsPage";
import { PermissionsPage } from "./pages/PermissionsPage";
import { ProfilePage } from "./pages/ProfilePage";
import { RegistrationsPage } from "./pages/RegistrationsPage";
import { TasksPage } from "./pages/TasksPage";
import { TeamsPage } from "./pages/TeamsPage";

function readRoute(): RouteKey {
  const key = window.location.hash.replace(/^#\/?/, "");
  const match = NAV_ITEMS.find((item) => item.key === key);
  return match?.key ?? "home";
}

export default function App() {
  const { me, loading, can } = useAuth();
  const [route, setRoute] = useState<RouteKey>(readRoute);

  useEffect(() => {
    const onHashChange = () => setRoute(readRoute());
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  }, []);

  useEffect(() => {
    if (!me) {
      return;
    }
    const item = NAV_ITEMS.find((entry) => entry.key === route);
    if (item?.permission && !can(item.permission)) {
      setRoute("home");
      window.location.hash = "#/home";
    }
  }, [me, route, can]);

  if (loading) {
    return (
      <main className="page">
        <p className="muted">正在恢复会话…</p>
      </main>
    );
  }

  if (!me) {
    return <LoginPage />;
  }

  const item = NAV_ITEMS.find((entry) => entry.key === route) ?? NAV_ITEMS[0];
  const allowed = !item.permission || can(item.permission);

  return (
    <Shell
      route={route}
      onNavigate={(key) => {
        window.location.hash = `#/${key}`;
        setRoute(key);
      }}
    >
      {route === "home" && <HomePage />}
      {route === "permissions" && <PermissionsPage />}
      {route === "profile" && allowed && <ProfilePage />}
      {route === "registrations" && allowed && <RegistrationsPage />}
      {route === "applications" && allowed && <ApplicationsPage />}
      {route === "approvals" && allowed && <ApprovalsPage />}
      {route === "notifications" && allowed && <NotificationsPage />}
      {route === "teams" && allowed && <TeamsPage />}
      {route === "tasks" && allowed && <TasksPage />}
      {route === "attendance" && allowed && <AttendancePage />}
      {!["home", "permissions", "profile", "registrations", "applications", "approvals", "notifications", "teams", "tasks", "attendance"].includes(
        route,
      ) &&
        allowed && <ModulePlaceholder item={item} />}
      {!["home", "permissions", "profile", "registrations", "applications", "approvals", "notifications", "teams", "tasks", "attendance"].includes(
        route,
      ) &&
        !allowed && (
        <main className="card">
          <h1>403</h1>
          <p className="error">当前账号没有访问该页面的权限（{item.permission}）。</p>
        </main>
      )}
    </Shell>
  );
}