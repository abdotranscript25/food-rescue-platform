import { createContext, useContext } from 'react';

export type Theme = 'light' | 'dark' | 'system';

export interface ThemeContextValue {
  theme: Theme; // choix de l'utilisateur
  resolvedTheme: 'light' | 'dark'; // thème réellement appliqué
  setTheme: (theme: Theme) => void;
}

export const ThemeContext = createContext<ThemeContextValue | null>(null);

// Remplace next-themes : même usage (resolvedTheme, setTheme), sans balise <script> rendue par React
// (React 19 signale une erreur quand un composant rend une balise <script>).
export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext);
  if (!ctx) {
    throw new Error('useTheme doit être utilisé à l\'intérieur de <ThemeProvider>.');
  }
  return ctx;
}