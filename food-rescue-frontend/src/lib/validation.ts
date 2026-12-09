// Règles de saisie du frontend : miroir de celles du serveur (InputRules côté Java).
// Le contrôle côté navigateur sert à guider l'utilisateur ; la vraie protection reste celle du serveur.

export const NAME_RE = /^\p{L}[\p{L}\p{M}'’ .-]{0,59}$/u;
export const PHONE_RE = /^\+?[0-9][0-9 ().-]{5,19}$/;
export const LABEL_RE = /^[\p{L}\p{N}][\p{L}\p{N}\p{M} .,'’°#/()&+%!:_-]*$/u;
// eslint-disable-next-line no-control-regex
export const FORBIDDEN_TEXT_RE = /[<>\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/;
export const LOCAL_IMAGE_RE = /^\/api\/products\/images\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg)$/;

export const MAX_IMAGE_BYTES = 2 * 1024 * 1024; // 2 Mo, comme le serveur
export const ALLOWED_IMAGE_TYPES = ['image/jpeg', 'image/png'];
export const ALLOWED_IMAGE_EXTENSIONS = ['jpg', 'jpeg', 'png'];

// Les fonctions « check » renvoient un message d'erreur, ou null si la valeur est valide.
const clean = (value?: string | null) => (value ?? '').trim().normalize('NFC');

export function checkName(label: string, value: string | undefined | null, required = true): string | null {
  const v = clean(value);
  if (!v) return required ? `Le champ « ${label} » est obligatoire.` : null;
  return NAME_RE.test(v) ? null : `« ${label} » : lettres, espaces, apostrophes et tirets uniquement (60 caractères maximum).`;
}

export function checkPhone(label: string, value: string | undefined | null, required = false): string | null {
  const v = clean(value);
  if (!v) return required ? `Le champ « ${label} » est obligatoire.` : null;
  return PHONE_RE.test(v) ? null : `« ${label} » n'est pas un numéro de téléphone valide.`;
}

export function checkLabel(label: string, value: string | undefined | null, max: number, required = false): string | null {
  const v = clean(value);
  if (!v) return required ? `Le champ « ${label} » est obligatoire.` : null;
  if (v.length > max) return `« ${label} » ne doit pas dépasser ${max} caractères.`;
  return LABEL_RE.test(v) ? null : `« ${label} » contient des caractères non autorisés (par exemple < > { }).`;
}

export function checkText(label: string, value: string | undefined | null, max: number, required = false): string | null {
  const v = clean(value);
  if (!v) return required ? `Le champ « ${label} » est obligatoire.` : null;
  if (v.length > max) return `« ${label} » ne doit pas dépasser ${max} caractères.`;
  return FORBIDDEN_TEXT_RE.test(v) ? `« ${label} » ne peut pas contenir de < > ni de caractères de contrôle.` : null;
}

// Adresse d'une image : https:// uniquement (jamais javascript:, data:, http:), ou fichier déjà envoyé à notre serveur
export function checkImageUrl(value: string | undefined | null): string | null {
  const v = clean(value);
  if (!v) return null;
  if (v.length > 500) return "L'adresse de l'image est trop longue (500 caractères maximum).";
  if (LOCAL_IMAGE_RE.test(v)) return null;
  try {
    const url = new URL(v);
    if (url.protocol === 'https:' && url.hostname && !url.username && !url.password) return null;
  } catch {
    // adresse mal formée : message ci-dessous
  }
  return "L'adresse de l'image doit commencer par https:// (ou provenir d'un fichier envoyé).";
}

export function checkImageFile(file: File): string | null {
  const extension = file.name.split('.').pop()?.toLowerCase() ?? '';
  if (!ALLOWED_IMAGE_EXTENSIONS.includes(extension) || !ALLOWED_IMAGE_TYPES.includes(file.type)) {
    return 'Format non autorisé : choisissez une image JPG ou PNG.';
  }
  if (file.size > MAX_IMAGE_BYTES) {
    return `Image trop volumineuse (${Math.round(MAX_IMAGE_BYTES / (1024 * 1024))} Mo maximum).`;
  }
  if (file.size === 0) return 'Le fichier est vide.';
  return null;
}
