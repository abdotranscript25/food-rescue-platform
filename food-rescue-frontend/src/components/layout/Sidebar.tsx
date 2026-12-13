import { NavLink } from 'react-router-dom';
import Logo from '@/components/brand/Logo';
import { NAV_ITEMS } from '@/components/layout/nav';
import { cn } from '@/lib/utils';
import { hasRole } from '@/lib/roles';
import { useAuthStore } from '@/store/authStore';

export default function Sidebar() {
  const role = useAuthStore((s) => s.role);

  if (!role) return null;

  const visibleItems = NAV_ITEMS.filter((item) => hasRole(role, ...item.roles));

  return (
    <aside className="fixed inset-y-0 left-0 z-30 hidden w-64 flex-col border-r bg-card/60 backdrop-blur-xl md:flex">
      <div className="flex h-16 items-center px-6">
        <NavLink to="/dashboard" aria-label="Food Rescue, accueil">
          <Logo size={34} />
        </NavLink>
      </div>

      <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-4">
        {visibleItems.map((item) => {
          const Icon = item.icon;
          return (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }: { isActive: boolean }) => // ⬅️ TYPAGE AJOUTÉ ICI
                cn(
                  'group relative flex items-center gap-3 rounded-xl px-3 py-2.5 text-sm font-medium transition-colors',
                  isActive
                    ? 'bg-primary/10 text-primary'
                    : 'text-muted-foreground hover:bg-accent hover:text-foreground'
                )
              }
            >
              {({ isActive }: { isActive: boolean }) => ( // ⬅️ TYPAGE AJOUTÉ ICI
                <>
                  <span
                    className={cn(
                      'absolute left-0 top-1/2 h-5 w-1 -translate-y-1/2 rounded-r-full bg-brand-gradient transition-opacity',
                      isActive ? 'opacity-100' : 'opacity-0'
                    )}
                  />
                  <Icon className="size-[18px] shrink-0" />
                  <span>{item.label}</span>
                </>
              )}
            </NavLink>
          );
        })}
      </nav>

      <div className="border-t p-4 text-xs text-muted-foreground">
        Un panier sauvé, c'est un repas qui ne finit pas à la poubelle.
      </div>
    </aside>
  );
}