import { cn } from '@/lib/utils';

interface LogoMarkProps {
  size?: number;
  className?: string;
}

// Pastille de marque : un carré arrondi en dégradé forêt → feuille → citron vert, avec une feuille tracée en blanc
export function LogoMark({ size = 36, className }: LogoMarkProps) {
  return (
    <span
      className={cn(
        'relative inline-grid shrink-0 place-items-center rounded-[28%] bg-brand-gradient text-white shadow-lg shadow-primary/30',
        className
      )}
      style={{ width: size, height: size }}
      aria-hidden
    >
      <svg
        viewBox="0 0 24 24"
        width={size * 0.58}
        height={size * 0.58}
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <path d="M11 20A7 7 0 0 1 9.8 6.1C15.5 5 17 4.48 19 2c1 2 2 4.18 2 8 0 5.5-4.78 10-10 10Z" />
        <path d="M2 21c0-3 1.85-5.36 5.08-6C9.5 14.52 12 13 13 12" />
      </svg>
    </span>
  );
}

interface LogoProps {
  size?: number;
  showText?: boolean;
  light?: boolean; // texte clair, pour les fonds sombres
  className?: string;
}

export default function Logo({ size = 36, showText = true, light = false, className }: LogoProps) {
  return (
    <span className={cn('inline-flex items-center gap-2.5', className)}>
      <LogoMark size={size} />
      {showText && (
        <span
          className={cn('font-display text-xl font-bold leading-none tracking-tight', light ? 'text-white' : 'text-foreground')}
        >
          Food <span className={light ? 'text-lime' : 'text-primary'}>Rescue</span>
        </span>
      )}
    </span>
  );
}
