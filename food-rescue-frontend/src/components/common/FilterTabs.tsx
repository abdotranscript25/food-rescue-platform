import { cn } from '@/lib/utils';

interface Tab<T extends string> {
  value: T;
  label: string;
  count?: number;
}

interface FilterTabsProps<T extends string> {
  tabs: Tab<T>[];
  value: T;
  onChange: (value: T) => void;
  className?: string;
}

// Onglets de filtre avec compteurs (listes de réservations, d'offres, de courses…)
export default function FilterTabs<T extends string>({ tabs, value, onChange, className }: FilterTabsProps<T>) {
  return (
    <div role="tablist" className={cn('inline-flex max-w-full gap-1 overflow-x-auto rounded-full bg-muted p-1', className)}>
      {tabs.map((tab) => {
        const active = tab.value === value;
        return (
          <button
            key={tab.value}
            role="tab"
            aria-selected={active}
            type="button"
            onClick={() => onChange(tab.value)}
            className={cn(
              'flex shrink-0 items-center gap-2 rounded-full px-4 py-2 text-sm font-medium transition-all',
              active ? 'bg-card text-foreground shadow-sm' : 'text-muted-foreground hover:text-foreground'
            )}
          >
            {tab.label}
            {tab.count !== undefined && (
              <span className={cn('rounded-full px-1.5 py-0.5 text-xs font-semibold', active ? 'bg-primary/12 text-primary' : 'bg-background/60')}>
                {tab.count}
              </span>
            )}
          </button>
        );
      })}
    </div>
  );
}
