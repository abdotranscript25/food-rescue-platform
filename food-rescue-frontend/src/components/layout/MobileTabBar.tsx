import { NavLink } from 'react-router-dom';
import { NAV_ITEMS } from '@/components/layout/nav';
import { cn } from '@/lib/utils';
import { hasRole } from '@/lib/roles';
import { useAuthStore } from '@/store/authStore';

// Barre de navigation du bas sur téléphone (remplace le menu latéral caché) : pratique pour les livreurs en déplacement
export default function MobileTabBar() {
  const role = useAuthStore((s) => s.role);
  if (!role) return null;

  const items = NAV_ITEMS.filter((item) => item.mobileRoles && hasRole(role, ...item.mobileRoles)).slice(0, 5);

  return (
    <nav
      aria-label="Navigation principale"
      className="glass pb-safe fixed inset-x-0 bottom-0 z-40 border-t md:hidden"
    >
      <ul className="mx-auto flex max-w-lg items-stretch justify-around px-2">
        {items.map((item) => {
          const Icon = item.icon;
          return (
            <li key={item.to} className="flex-1">
              <NavLink
                to={item.to}
                className={({ isActive }: { isActive: boolean }) => // ⬅️ TYPAGE AJOUTÉ ICI
                  cn(
                    'relative flex flex-col items-center gap-1 px-1 py-2.5 text-[11px] font-medium transition-colors',
                    isActive ? 'text-primary' : 'text-muted-foreground'
                  )
                }
              >
                {({ isActive }: { isActive: boolean }) => ( // ⬅️ TYPAGE AJOUTÉ ICI
                  <>
                    <span
                      className={cn(
                        'absolute top-0 h-[3px] w-8 rounded-b-full bg-brand-gradient transition-opacity',
                        isActive ? 'opacity-100' : 'opacity-0'
                      )}
                    />
                    <Icon className={cn('size-5 transition-transform', isActive && 'scale-110')} />
                    <span>{item.short}</span>
                  </>
                )}
              </NavLink>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}