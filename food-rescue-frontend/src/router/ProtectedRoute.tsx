import { Navigate, Outlet } from 'react-router-dom';
import { hasRole } from '@/lib/roles';
import { useAuthStore } from '@/store/authStore';

interface ProtectedRouteProps {
  allowedRoles?: string[];
}

export default function ProtectedRoute({ allowedRoles }: ProtectedRouteProps) {
  const { isAuthenticated, role } = useAuthStore();

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  // Les rôles sont comparés sans le préfixe "ROLE_" (le backend renvoie parfois l'un, parfois l'autre)
  if (allowedRoles && role && !hasRole(role, ...allowedRoles)) {
    return <Navigate to="/dashboard" replace />;
  }

  return <Outlet />;
}
