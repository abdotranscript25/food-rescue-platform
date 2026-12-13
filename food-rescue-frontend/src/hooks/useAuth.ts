import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { authApi } from '@/api/authApi';
import { useAuthStore } from '@/store/authStore';

export const useAuth = () => {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const {
    id,
    email,
    role,
    firstName,
    lastName,
    mfaEnabled,
    isAuthenticated,
    setAuth,
    logout
  } = useAuthStore();

  const handleLogout = async (message?: string) => {
    try {
      await authApi.logout(); // le serveur expire le cookie de session
    } catch {
      // même si le serveur ne répond pas, on ferme la session côté interface
    }
    logout();
    queryClient.clear(); // plus aucune donnée de l'ancien utilisateur en cache
    navigate('/login', message ? { state: { message } } : undefined);
  };

  return {
    id,
    merchantId: id, // Alias pratique pour les pages marchandes
    email,
    role,
    firstName,
    lastName,
    mfaEnabled,
    isAuthenticated,
    setAuth,
    logout: handleLogout,
  };
};
