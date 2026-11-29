// Décodage du JWT pour extraire l'UUID utilisateur (repli si la réponse du backend ne contient pas l'identifiant)
export function extractUserIdFromJwt(token: string): string | null {
  try {
    const base64Url = token.split('.')[1];
    const base64 = base64Url.replace(/-/g, '+').replace(/_/g, '/');
    const jsonPayload = decodeURIComponent(
      atob(base64)
        .split('')
        .map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
        .join('')
    );
    const decoded = JSON.parse(jsonPayload);
    const extracted = decoded.id || decoded.userId || decoded.merchantId || decoded.consumerId || decoded.sub || null;
    return extracted ? String(extracted) : null;
  } catch {
    return null;
  }
}
