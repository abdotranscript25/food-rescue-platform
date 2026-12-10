import axiosClient from './axiosClient';
import { DeliveryStatus, type Delivery } from '@/types/delivery'; // ⬅️ CORRECTION ICI

export const deliveryApi = {
  // Récupérer les courses en attente (PENDING)
  getAvailableDeliveries: async (): Promise<Delivery[]> => {
    const response = await axiosClient.get('/api/deliveries/available');
    return response.data;
  },

  // Récupérer les courses du livreur connecté
  getDriverDeliveries: async (): Promise<Delivery[]> => {
    const response = await axiosClient.get('/api/deliveries/driver');
    return response.data;
  },

  // Accepter une course
  acceptDelivery: async (deliveryId: number): Promise<Delivery> => {
    const response = await axiosClient.post(`/api/deliveries/${deliveryId}/accept`);
    return response.data;
  },

  // Mettre à jour le statut d'une course
  updateStatus: async (deliveryId: number, status: DeliveryStatus): Promise<Delivery> => {
    const response = await axiosClient.put(`/api/deliveries/${deliveryId}/status?status=${status}`);
    return response.data;
  },

  // Récupérer la livraison liée à une réservation (pour le client)
  getDeliveryByReservationId: async (reservationId: number): Promise<Delivery | null> => {
    try {
      const response = await axiosClient.get(`/api/deliveries/reservation/${reservationId}`);
      return response.data;
    } catch (error: unknown) { // ⬅️ CORRIGÉ : any -> unknown
      // On cast error pour vérifier si c'est une AxiosError (qui contient response)
      const err = error as { response?: { status?: number } };
      if (err.response?.status === 404) return null; // Pas encore de livraison
      throw error;
    }
  },
};