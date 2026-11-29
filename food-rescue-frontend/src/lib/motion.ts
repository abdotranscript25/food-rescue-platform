import type { CSSProperties } from 'react';

// Décalage d'apparition pour les listes (classe .reveal) : les 12 premiers éléments seulement, pour rester fluide
export function stagger(index: number, step = 45): CSSProperties {
  return { animationDelay: `${Math.min(index, 12) * step}ms` };
}
