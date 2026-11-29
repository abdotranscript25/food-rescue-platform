export type Role = 'CONSUMER' | 'MERCHANT' | 'DRIVER' | 'ADMIN'; // ⬅️ AJOUT DRIVER

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  firstName: string;
  lastName: string;
  email: string;
  password: string;
  phone?: string;
  role: Role;
  address?: string;
  city?: string;
  vehicleType?: string; // ⬅️ AJOUT POUR LE LIVREUR
}

export interface AuthResponse {
  id?: string; // 👈 Modifié en string (UUID)
  token?: string;
  partialToken?: string;
  email: string;
  role: Role;
  firstName: string;
  lastName: string;
  mfaRequired: boolean;
}

export interface MfaValidateRequest {
  partialToken: string;
  code: string;
}

export interface MfaVerifyRequest {
  code: string;
}

export interface MfaSetupResponse {
  qrCodeImage: string;
  otpauthUri: string;
  secret: string;
}