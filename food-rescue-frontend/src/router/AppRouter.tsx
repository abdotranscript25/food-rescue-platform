import { Suspense, lazy } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import BrandLoader from '@/components/brand/BrandLoader';
import MainLayout from '@/components/layout/MainLayout';
import ProtectedRoute from './ProtectedRoute';

// Chaque page est chargée à la demande : l'animation de marque s'affiche pendant le téléchargement
const LoginPage = lazy(() => import('@/pages/LoginPage'));
const RegisterPage = lazy(() => import('@/pages/RegisterPage'));
const MfaPage = lazy(() => import('@/pages/MfaPage'));
const MfaSecurityPage = lazy(() => import('@/pages/MfaSecurityPage'));
const DashboardPage = lazy(() => import('@/pages/DashboardPage'));
const OfferListPage = lazy(() => import('@/pages/OfferListPage'));
const OfferDetailPage = lazy(() => import('@/pages/OfferDetailPage'));
const MyProductsPage = lazy(() => import('@/pages/MyProductsPage'));
const MyOffersPage = lazy(() => import('@/pages/MyOffersPage'));
const ConsumerOffersPage = lazy(() => import('@/pages/ConsumerOffersPage'));
const MyReservationsPage = lazy(() => import('@/pages/MyReservationsPage'));
const MerchantReservationsPage = lazy(() => import('@/pages/MerchantReservationsPage'));
const ProfilePage = lazy(() => import('@/pages/ProfilePage'));
const MerchantsPage = lazy(() => import('@/pages/MerchantsPage'));
const PaymentSuccessPage = lazy(() => import('@/pages/PaymentSuccessPage'));
const PaymentCancelPage = lazy(() => import('@/pages/PaymentCancelPage'));
const DriverDeliveriesPage = lazy(() => import('@/pages/DriverDeliveriesPage'));

export default function AppRouter() {
  return (
    <BrowserRouter>
      <Suspense fallback={<BrandLoader fullscreen />}>
        <Routes>
          {/* ============================================ */}
          {/* Routes publiques                             */}
          {/* ============================================ */}
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/mfa" element={<MfaPage />} />

          {/* ============================================ */}
          {/* Routes protégées globalement                 */}
          {/* ============================================ */}
          <Route element={<ProtectedRoute />}>
            <Route element={<MainLayout />}>
              {/* Dashboard accessible à tous les connectés */}
              <Route path="/dashboard" element={<DashboardPage />} />

              {/* Sécurité et MFA */}
              <Route path="/security" element={<MfaSecurityPage />} />

              {/* Profil utilisateur */}
              <Route path="/profile" element={<ProfilePage />} />

              {/* Offres générales */}
              <Route path="/offers" element={<OfferListPage />} />
              <Route path="/offers/:id" element={<OfferDetailPage />} />

              {/* Retours de Stripe */}
              <Route path="/payment-success" element={<PaymentSuccessPage />} />
              <Route path="/payment-cancel" element={<PaymentCancelPage />} />

              {/* ============================================ */}
              {/* Routes - Réservé aux CONSOMMATEURS           */}
              {/* ============================================ */}
              <Route element={<ProtectedRoute allowedRoles={['CONSUMER', 'ADMIN']} />}>
                <Route path="/consumer/offers" element={<ConsumerOffersPage />} />
                <Route path="/reservations" element={<MyReservationsPage />} />
                <Route path="/merchants" element={<MerchantsPage />} />
              </Route>

              {/* ============================================ */}
              {/* Réservations Clients - Réservé aux MARCHANDS */}
              {/* ============================================ */}
              <Route element={<ProtectedRoute allowedRoles={['MERCHANT', 'ADMIN']} />}>
                <Route path="/merchant/reservations" element={<MerchantReservationsPage />} />
                <Route path="/my-products" element={<MyProductsPage />} />
                <Route path="/my-offers" element={<MyOffersPage />} />
              </Route>

              {/* ============================================ */}
              {/* Routes - Réservé aux LIVREURS (DRIVER)       */}
              {/* ============================================ */}
              <Route element={<ProtectedRoute allowedRoles={['DRIVER']} />}>
                <Route path="/driver/deliveries" element={<DriverDeliveriesPage />} />
              </Route>
            </Route>
          </Route>

          {/* ============================================ */}
          {/* Redirections automatiques                    */}
          {/* ============================================ */}
          <Route path="/" element={<Navigate to="/dashboard" replace />} />
          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Routes>
      </Suspense>
    </BrowserRouter>
  );
}
