import axiosClient from './axiosClient';
import type { UserProfile } from '@/types/user';

export const userApi = {
  getProfileById: async (id: string): Promise<UserProfile> => {
    const { data } = await axiosClient.get<UserProfile>(`/api/users/profiles/${id}`);
    return data;
  },

  getProfileByEmail: async (email: string): Promise<UserProfile> => {
    const { data } = await axiosClient.get<UserProfile>(`/api/users/profiles/email/${email}`);
    return data;
  },

  // ⬇️ AJOUT : Permet de mettre à jour le profil (ex: isAvailable pour le livreur)
  updateProfile: async (id: string, updateData: Partial<UserProfile>): Promise<UserProfile> => {
    const { data } = await axiosClient.put<UserProfile>(`/api/users/profiles/${id}`, updateData);
    return data;
  },
};