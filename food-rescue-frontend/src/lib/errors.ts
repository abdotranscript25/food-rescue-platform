import axios from 'axios';

// Message à afficher à l'utilisateur : celui renvoyé par le backend (champ "message") ou, à défaut, un texte de secours.
// Les messages techniques d'axios ("Request failed with status code 500") ne sont jamais affichés.
export function getErrorMessage(error: unknown, fallback = 'Une erreur est survenue. Veuillez réessayer.'): string {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as { message?: string } | string | undefined;
    if (typeof data === 'string' && data.trim() && !data.trim().startsWith('<')) return data;
    if (data && typeof data === 'object' && data.message) return data.message;
    if (!error.response) return 'Impossible de joindre le serveur. Vérifiez votre connexion.';
    return fallback;
  }
  if (error instanceof Error && error.message) return error.message;
  return fallback;
}

export function getErrorStatus(error: unknown): number | undefined {
  return axios.isAxiosError(error) ? error.response?.status : undefined;
}
