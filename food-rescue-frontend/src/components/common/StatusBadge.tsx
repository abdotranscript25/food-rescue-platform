import {
  Ban,
  CheckCircle2,
  CircleDot,
  Clock,
  Navigation,
  Package,
  PackageCheck,
  Pencil,
  Truck,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import { cn } from '@/lib/utils';

export type StatusKind = 'reservation' | 'delivery' | 'offer';
type Tone = 'success' | 'info' | 'warning' | 'danger' | 'neutral' | 'violet';

const TONES: Record<Tone, string> = {
  success: 'bg-primary/12 text-primary',
  info: 'bg-sky-500/12 text-sky-700 dark:text-sky-300',
  warning: 'bg-citrus/15 text-[oklch(0.5_0.13_55)] dark:text-citrus',
  danger: 'bg-destructive/12 text-destructive',
  neutral: 'bg-muted text-muted-foreground',
  violet: 'bg-violet-500/12 text-violet-700 dark:text-violet-300',
};

interface StatusDef {
  label: string;
  tone: Tone;
  icon: LucideIcon;
}

const STATUSES: Record<StatusKind, Record<string, StatusDef>> = {
  reservation: {
    PENDING: { label: 'En attente de paiement', tone: 'warning', icon: Clock },
    CONFIRMED: { label: 'Confirmée', tone: 'info', icon: CheckCircle2 },
    COMPLETED: { label: 'Terminée', tone: 'success', icon: PackageCheck },
    DELIVERED: { label: 'Terminée', tone: 'success', icon: PackageCheck },
    VALIDATED: { label: 'Terminée', tone: 'success', icon: PackageCheck },
    CANCELLED: { label: 'Annulée', tone: 'danger', icon: Ban },
    EXPIRED: { label: 'Expirée', tone: 'neutral', icon: Clock },
  },
  delivery: {
    PENDING: { label: "En attente d'un livreur", tone: 'warning', icon: Clock },
    ASSIGNED: { label: 'Livreur en route', tone: 'violet', icon: Truck },
    PICKED_UP: { label: 'En cours de livraison', tone: 'info', icon: Navigation },
    DELIVERED: { label: 'Livrée', tone: 'success', icon: CheckCircle2 },
    CANCELLED: { label: 'Annulée', tone: 'danger', icon: Ban },
  },
  offer: {
    DRAFT: { label: 'Brouillon', tone: 'neutral', icon: Pencil },
    PUBLISHED: { label: 'Publiée', tone: 'info', icon: CircleDot },
    AVAILABLE: { label: 'En ligne', tone: 'success', icon: CircleDot },
    SOLD_OUT: { label: 'Épuisée', tone: 'warning', icon: Package },
    EXPIRED: { label: 'Expirée', tone: 'neutral', icon: Clock },
    CANCELLED: { label: 'Annulée', tone: 'danger', icon: Ban },
  },
};

export function statusLabel(kind: StatusKind, status?: string | null): string {
  const key = (status ?? '').toUpperCase();
  return STATUSES[kind][key]?.label ?? (status ?? 'Inconnu');
}

interface StatusBadgeProps {
  kind: StatusKind;
  status?: string | null;
  className?: string;
}

export default function StatusBadge({ kind, status, className }: StatusBadgeProps) {
  const key = (status ?? '').toUpperCase();
  const def = STATUSES[kind][key];
  const Icon = def?.icon ?? CircleDot;

  return (
    <span
      className={cn(
        'inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold',
        TONES[def?.tone ?? 'neutral'],
        className
      )}
    >
      <Icon className="size-3.5" />
      {def?.label ?? status ?? 'Inconnu'}
    </span>
  );
}
