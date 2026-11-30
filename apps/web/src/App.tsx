import { useEffect, useState } from "react";
import { useAuth } from "./auth";
import { NAV_ITEMS, Shell, type RouteKey } from "./components/Shell";
import { ApplicationsPage } from "./pages/ApplicationsPage";
import { ContestsPage } from "./pages/ContestsPage";
import { AttendancePage } from "./pages/AttendancePage";
import { ApprovalsPage } from "./pages/ApprovalsPage";
import { ExportsPage } from "./pages/ExportsPage";
import { HomePage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { ModulePlaceholder } from "./pages/ModulePlaceholder";
import { NewbiePage } from "./pages/NewbiePage";
import { NotificationsPage } from "./pages/NotificationsPage";
import { PermissionsPage } from "./pages/PermissionsPage";
import { ProfilePage } from "./pages/ProfilePage";
import { RegistrationsPage } from "./pages/RegistrationsPage";
import { TasksPage } from "./pages/TasksPage";
import { TeamsPage } from "./pages/TeamsPage";
import { OrgPage } from "./pages/OrgPage";
import { CategoryPage } from "./pages/CategoryPage";
import { ProblemsPage } from "./pages/ProblemsPage";
import { AdminPage } from "./pages/AdminPage";
import { AbilityPage } from "./pages/AbilityPage";
import { AssessmentPage } from "./pages/AssessmentPage";
import { MentorshipPage } from "./pages/MentorshipPage";
import { NewbieProfilePage } from "./pages/NewbieProfilePage";
import { SeasonPage } from "./pages/SeasonPage";
import { ProblemSetsPage } from "./pages/ProblemSetsPage";
import { TeamWorkPage } from "./pages/TeamWorkPage";
import { FinancePage } from "./pages/FinancePage";
import { AssetsPage } from "./pages/AssetsPage";
import { ActivitiesPage } from "./pages/ActivitiesPage";
import { GovernancePage } from "./pages/GovernancePage";
import { MbtiPage, RecommendationsPage } from "./pages/MbtiPage";
import { SummerPage } from "./pages/SummerPage";
import { AttachmentsPage } from "./pages/AttachmentsPage";
import { ImportPage } from "./pages/ImportPage";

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
      {route === "contests" && allowed && <ContestsPage />}
      {route === "newbie" && allowed && <NewbiePage />}
      {route === "exports" && allowed && <ExportsPage />}
      {route === "org" && allowed && <OrgPage />}
      {route === "categories" && allowed && <CategoryPage />}
      {route === "problems" && allowed && <ProblemsPage />}
      {route === "admin" && allowed && <AdminPage />}
      {route === "ability" && allowed && <AbilityPage />}
      {route === "assessment" && allowed && <AssessmentPage />}
      {route === "mentorship" && allowed && <MentorshipPage />}
      {route === "newbieprofile" && allowed && <NewbieProfilePage />}
        {route === "season" && allowed && <SeasonPage />}
        {route === "problemsets" && allowed && <ProblemSetsPage />}
        {route === "teamwork" && allowed && <TeamWorkPage />}
        {route === "finance" && allowed && <FinancePage />}
        {route === "assets" && allowed && <AssetsPage />}
        {route === "activities" && allowed && <ActivitiesPage />}
        {route === "governance" && allowed && <GovernancePage />}
        {route === "mbti" && allowed && <MbtiPage />}
        {route === "recommend" && allowed && <RecommendationsPage />}
        {route === "summer" && allowed && <SummerPage />}
        {route === "attachments" && allowed && <AttachmentsPage />}
        {route === "imports" && allowed && <ImportPage />}
      {!["home", "permissions", "profile", "registrations", "applications", "approvals", "notifications", "teams", "tasks", "attendance", "contests", "newbie", "exports", "org", "categories", "problems", "admin", "ability", "assessment", "mentorship", "newbieprofile", "season", "problemsets", "teamwork", "finance", "assets", "activities", "governance", "mbti", "recommend", "summer", "attachments", "imports"].includes(
        route,
      ) &&
        allowed && <ModulePlaceholder item={item} />}
      {!["home", "permissions", "profile", "registrations", "applications", "approvals", "notifications", "teams", "tasks", "attendance", "contests", "newbie", "exports", "org", "categories", "problems", "admin", "ability", "assessment", "mentorship", "newbieprofile", "season", "problemsets", "teamwork", "finance", "assets", "activities", "governance", "mbti", "recommend", "summer", "attachments", "imports"].includes(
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