import axiosClient from './axiosClient';

export interface ProductResponse {
  id: string; // ⬅️ CORRIGÉ : any -> string
  name: string;
  description: string;
  category: string;
  imageUrl?: string;
  allergens?: string;
  isPerishable?: boolean;
  merchantId?: string;
  createdAt?: string;
}

export interface ProductRequest {
  name: string;
  description: string;
  category: string;
  imageUrl?: string;
  allergens?: string;
  isPerishable?: boolean;
  merchantId?: string;
}

export const productApi = {
  getAllProducts: async (): Promise<ProductResponse[]> => {
    const { data } = await axiosClient.get<ProductResponse[]>('/api/products');
    return data;
  },

  getProductsByMerchant: async (merchantId: string): Promise<ProductResponse[]> => {
    const { data } = await axiosClient.get<ProductResponse[]>(`/api/products/merchant/${merchantId}`);
    return data;
  },

  // ⬇️ CORRIGÉ : any -> string
  getProductById: async (id: string): Promise<ProductResponse> => {
    const { data } = await axiosClient.get<ProductResponse>(`/api/products/${id}`);
    return data;
  },

  getProductsByCategory: async (category: string): Promise<ProductResponse[]> => {
    const { data } = await axiosClient.get<ProductResponse[]>(`/api/products/category/${category}`);
    return data;
  },

  createProduct: async (request: ProductRequest): Promise<ProductResponse> => {
    const { data } = await axiosClient.post<ProductResponse>('/api/products', request);
    return data;
  },

  // ⬇️ CORRIGÉ : any -> string
  updateProduct: async (id: string, request: ProductRequest): Promise<ProductResponse> => {
    const { data } = await axiosClient.put<ProductResponse>(`/api/products/${id}`, request);
    return data;
  },

  // ⬇️ CORRIGÉ : any -> string
  deleteProduct: async (id: string): Promise<void> => {
    await axiosClient.delete(`/api/products/${id}`);
  },
};