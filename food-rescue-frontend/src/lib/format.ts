const API_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080';

export function formatMAD(value?: number | null): string {
  const n = typeof value === 'number' && !Number.isNaN(value) ? value : 0;
  return `${n.toLocaleString('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} MAD`;
}

export function formatDateTime(value?: string | null): string {
  if (!value) return 'N/A';
  return new Date(value).toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' });
}

export function formatDate(value?: string | null): string {
  if (!value) return 'N/A';
  return new Date(value).toLocaleDateString('fr-FR', { dateStyle: 'medium' });
}

// Les images renvoyées par l'API peuvent être des chemins relatifs : on les rattache à l'adresse de l'API (plus de localhost en dur)
export function resolveImageUrl(url?: string | null): string | null {
  if (!url) return null;
  if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('data:')) return url;
  return `${API_URL}${url.startsWith('/') ? '' : '/'}${url}`;
}

export interface TimeLeft {
  label: string;
  urgent: boolean;
  expired: boolean;
}

export function timeUntil(expiresAt?: string | null): TimeLeft {
  if (!expiresAt) return { label: 'Sans date limite', urgent: false, expired: false };
  const diff = new Date(expiresAt).getTime() - Date.now();
  if (diff <= 0) return { label: 'Expirée', urgent: true, expired: true };
  const minutes = Math.floor(diff / 60000);
  if (minutes < 60) return { label: `Expire dans ${Math.max(1, minutes)} min`, urgent: true, expired: false };
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return { label: `Expire dans ${hours} h`, urgent: hours < 6, expired: false };
  const days = Math.floor(hours / 24);
  if (days < 7) return { label: `Expire dans ${days} j`, urgent: false, expired: false };
  return { label: `Expire le ${formatDate(expiresAt)}`, urgent: false, expired: false };
}

export function initials(firstName?: string | null, lastName?: string | null): string {
  return `${firstName?.[0] ?? ''}${lastName?.[0] ?? ''}`.toUpperCase() || 'U';
}
