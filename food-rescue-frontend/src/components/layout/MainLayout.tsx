import { Suspense, useEffect } from 'react';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import BrandLoader from '@/components/brand/BrandLoader';
import Header from '@/components/layout/Header';
import IdleSessionDialog from '@/components/layout/IdleSessionDialog';
import MobileTabBar from '@/components/layout/MobileTabBar';
import Sidebar from '@/components/layout/Sidebar';
import { authApi } from '@/api/authApi';
import { useAuth } from '@/hooks/useAuth';
import { useIdleSession } from '@/hooks/useIdleSession';
import { getErrorStatus } from '@/lib/errors';
import { useAuthStore } from '@/store/authStore';
import type { Role } from '@/types/auth';

export default function MainLayout() {
  const location = useLocation();
  const navigate = useNavigate();
  const { mfaEnabled, setAuth, logout } = useAuthStore();
  const { logout: logoutAndLeave } = useAuth();

  // Déconnexion automatique après une période d'inactivité (avertissement 1 minute avant) ; session prolongée tant que l'utilisateur est actif
  const { warning, secondsLeft, stayConnected } = useIdleSession(() => {
    void logoutAndLeave("Votre session a expiré après une période d'inactivité. Reconnectez-vous pour continuer.");
  });

  // Vérifie que la session (cookie) est toujours valide et rafraîchit les infos du compte (ex : MFA activée)
  const { data: me, error } = useQuery({
    queryKey: ['session'],
    queryFn: authApi.getCurrentUser,
    retry: false,
    staleTime: 5 * 60_000,
    refetchOnWindowFocus: true,
  });

  useEffect(() => {
    const status = getErrorStatus(error);
    if (status === 401 || status === 403) {
      logout();
      navigate('/login', { replace: true });
    }
  }, [error, logout, navigate]);

  useEffect(() => {
    if (me && me.mfaEnabled !== mfaEnabled) {
      setAuth({
        id: me.id,
        email: me.email,
        role: me.role as Role,
        firstName: me.firstName,
        lastName: me.lastName,
        mfaEnabled: me.mfaEnabled,
      });
    }
  }, [me, mfaEnabled, setAuth]);

  return (
    <div className="app-bg min-h-screen">
      <Sidebar />
      <div className="md:pl-64">
        <Header />
        <main className="mx-auto max-w-[1360px] px-4 pb-28 pt-6 md:px-8 md:pb-12 md:pt-8">
          <Suspense fallback={<BrandLoader label="Chargement de la page…" />}>
            <div key={location.pathname} className="page-enter">
              <Outlet />
            </div>
          </Suspense>
        </main>
      </div>
      <MobileTabBar />
      <IdleSessionDialog open={warning} secondsLeft={secondsLeft} onStay={stayConnected} onLogout={() => void logoutAndLeave()} />
    </div>
  );
}
