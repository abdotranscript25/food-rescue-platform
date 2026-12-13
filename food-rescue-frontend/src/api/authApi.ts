import axiosClient from './axiosClient';
import type {
  AuthResponse,
  LoginRequest,
  MfaSetupResponse,
  MfaValidateRequest,
  MfaVerifyRequest,
  RegisterRequest,
} from '@/types/auth';

export interface CurrentUser {
  id: string;
  firstName: string;
  lastName: string;
  email: string;
  phone?: string | null;
  role: string;
  status?: string;
  mfaEnabled: boolean;
}

export const authApi = {
  register: async (data: RegisterRequest): Promise<AuthResponse> => {
    const response = await axiosClient.post<AuthResponse>('/api/auth/register', data);
    return response.data;
  },

  login: async (data: LoginRequest): Promise<AuthResponse> => {
    const response = await axiosClient.post<AuthResponse>('/api/auth/login', data);
    return response.data;
  },

  // ⬇️ AJOUT : déconnexion réelle (le serveur expire le cookie HttpOnly)
  logout: async (): Promise<void> => {
    await axiosClient.post('/api/auth/logout');
  },

  // ⬇️ AJOUT : renouvelle la session (nouveau cookie) tant que l'utilisateur est actif
  refresh: async (): Promise<void> => {
    await axiosClient.post('/api/auth/refresh');
  },

  mfaValidate: async (data: MfaValidateRequest): Promise<AuthResponse> => {
    const response = await axiosClient.post<AuthResponse>('/api/auth/mfa/validate', data);
    return response.data;
  },

  mfaSetup: async (): Promise<MfaSetupResponse> => {
    const response = await axiosClient.post<MfaSetupResponse>('/api/auth/mfa/setup');
    return response.data;
  },

  mfaVerify: async (data: MfaVerifyRequest): Promise<void> => {
    await axiosClient.post('/api/auth/mfa/verify', data);
  },

  // Profil / état de l'utilisateur connecté (incluant mfaEnabled). Sert aussi à vérifier que la session est toujours valide.
  getCurrentUser: async (): Promise<CurrentUser> => {
    const response = await axiosClient.get<CurrentUser>('/api/auth/me');
    return response.data;
  },
};