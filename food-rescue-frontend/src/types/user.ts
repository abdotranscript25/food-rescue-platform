export interface UserProfile {
  id: string; // 👈 Modifié en string (UUID)
  firstName: string;
  lastName: string;
  email: string;
  phone: string | null;
  address: string | null;
  city: string | null;

  // ⬇️ AJOUT POUR LA GÉOLOCALISATION
  latitude?: number | null;
  longitude?: number | null;
  // ----------------------------------

  role?: string; // ⬅️ AJOUTÉ (utile pour identifier le rôle côté front)
  vehicleType?: string | null; // ⬅️ AJOUT POUR LE LIVREUR
  isAvailable?: boolean | null; // ⬅️ AJOUT POUR LE LIVREUR
  createdAt: string;
  updatedAt: string;
}