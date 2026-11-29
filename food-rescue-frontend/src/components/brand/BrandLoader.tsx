import { cn } from '@/lib/utils';

interface BrandLoaderProps {
  fullscreen?: boolean; // couvre tout l'écran (actions longues : connexion, paiement...)
  label?: string;
  className?: string;
}

// Animation de chargement de la marque : la feuille se dessine dans son carré, le halo respire,
// la barre sous le nom défile. Même rendu que l'écran de démarrage de index.html.
export default function BrandLoader({ fullscreen = false, label, className }: BrandLoaderProps) {
  return (
    <div
      role="status"
      aria-live="polite"
      className={cn(
        'flex flex-col items-center justify-center',
        fullscreen
          ? 'fixed inset-0 z-[110] bg-background/80 backdrop-blur-md animate-in fade-in duration-200'
          : 'min-h-[55vh] w-full',
        className
      )}
    >
      <div className="relative grid place-items-center">
        <span className="absolute size-56 animate-glow rounded-full bg-primary/25 blur-3xl" />
        <div className="relative grid size-16 animate-mark place-items-center rounded-2xl border-2 border-primary/70 bg-card/70 shadow-xl shadow-primary/20 backdrop-blur">
          <svg
            viewBox="0 0 24 24"
            className="size-9 stroke-primary"
            fill="none"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden
          >
            <path
              pathLength={1}
              style={{ strokeDasharray: 1, strokeDashoffset: 1, animation: 'draw 1.6s ease-in-out infinite alternate' }}
              d="M11 20A7 7 0 0 1 9.8 6.1C15.5 5 17 4.48 19 2c1 2 2 4.18 2 8 0 5.5-4.78 10-10 10Z"
            />
            <path
              pathLength={1}
              style={{ strokeDasharray: 1, strokeDashoffset: 1, animation: 'draw 1.6s ease-in-out 0.25s infinite alternate' }}
              d="M2 21c0-3 1.85-5.36 5.08-6C9.5 14.52 12 13 13 12"
            />
          </svg>
        </div>
      </div>

      <p className="relative mt-5 font-display text-lg font-bold tracking-tight">
        Food <span className="text-primary">Rescue</span>
      </p>
      <div className="relative mt-2 h-[3px] w-20 overflow-hidden rounded-full bg-primary/15">
        <span className="block h-full w-1/2 animate-bar rounded-full bg-primary" />
      </div>
      {label && <p className="relative mt-4 text-sm text-muted-foreground">{label}</p>}
    </div>
  );
}

// Petit indicateur pour les boutons et les zones locales : une feuille qui tourne
export function LeafSpinner({ className }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      className={cn('size-4 animate-leaf', className)}
      fill="none"
      stroke="currentColor"
      strokeWidth="2.2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden
    >
      <path d="M11 20A7 7 0 0 1 9.8 6.1C15.5 5 17 4.48 19 2c1 2 2 4.18 2 8 0 5.5-4.78 10-10 10Z" />
      <path d="M2 21c0-3 1.85-5.36 5.08-6C9.5 14.52 12 13 13 12" />
    </svg>
  );
}
