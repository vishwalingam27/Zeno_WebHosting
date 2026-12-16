import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '../layouts/AppLayout';
import { AuthLayout } from '../layouts/AuthLayout';
import { PublicLayout } from '../layouts/PublicLayout';
import DashboardPage from '../pages/DashboardPage';
import LandingPage from '../pages/LandingPage';
import LoginPage from '../pages/LoginPage';
import MyWebsitesPage from '../pages/MyWebsitesPage';
import NotFoundPage from '../pages/NotFoundPage';
import ProfileSettingsPage from '../pages/ProfileSettingsPage';
import RegisterPage from '../pages/RegisterPage';
import UploadWebsitePage from '../pages/UploadWebsitePage';
import WebsiteDetailsPage from '../pages/WebsiteDetailsPage';
import { GuestRoute } from './GuestRoute';
import { ProtectedRoute } from './ProtectedRoute';
import { ScrollToTop } from './ScrollToTop';

/**
 * Route table for the whole application.
 *
 * - Public routes render inside the marketing/public shell.
 * - `/login` and `/register` are only reachable by guests.
 * - Everything else requires an authenticated session.
 */
export default function AppRoutes() {
  return (
    <>
      <ScrollToTop />
      <Routes>
        <Route element={<PublicLayout />}>
          <Route path="/" element={<LandingPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>

        <Route element={<GuestRoute />}>
          <Route element={<AuthLayout />}>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/register" element={<RegisterPage />} />
          </Route>
        </Route>

        <Route element={<ProtectedRoute />}>
          <Route element={<AppLayout />}>
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/upload" element={<UploadWebsitePage />} />
            <Route path="/websites" element={<MyWebsitesPage />} />
            <Route path="/websites/:id" element={<WebsiteDetailsPage />} />
            <Route path="/settings" element={<ProfileSettingsPage />} />
          </Route>
        </Route>
      </Routes>
    </>
  );
}
