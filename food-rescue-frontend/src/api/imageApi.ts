import axiosClient from './axiosClient';

export const imageApi = {
  // Envoie une image de produit (JPG/PNG, 2 Mo max) et renvoie son adresse sur notre serveur
  uploadProductImage: async (file: File, onProgress?: (percent: number) => void): Promise<string> => {
    const form = new FormData();
    form.append('file', file);
    const response = await axiosClient.post<{ url: string }>('/api/products/images', form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 60_000,
      onUploadProgress: (event) => {
        if (event.total) onProgress?.(Math.round((event.loaded * 100) / event.total));
      },
    });
    return response.data.url;
  },
};