import type { ReactNode } from 'react';
import type { LucideIcon } from 'lucide-react';
import { cn } from '@/lib/utils';

interface EmptyStateProps {
  icon: LucideIcon;
  title: string;
  description?: string;
  action?: ReactNode;
  className?: string;
}

export default function EmptyState({ icon: Icon, title, description, action, className }: EmptyStateProps) {
  return (
    <div className={cn('surface flex flex-col items-center px-6 py-14 text-center', className)}>
      <div className="relative mb-5 grid size-20 place-items-center rounded-full bg-accent text-primary">
        <span className="absolute inset-0 rounded-full border-2 border-dashed border-primary/30" />
        <Icon className="size-8" />
      </div>
      <h3 className="font-display text-xl font-semibold">{title}</h3>
      {description && <p className="mt-1.5 max-w-md text-sm text-muted-foreground">{description}</p>}
      {action && <div className="mt-6">{action}</div>}
    </div>
  );
}
