import { useIsFetching, useIsMutating } from '@tanstack/react-query';
import { cn } from '@/lib/utils';

// Barre de progression en haut de l'écran : visible dès qu'une donnée se charge ou qu'une action est en cours.
// Elle disparaît en fondu (transition CSS) quand tout est terminé.
export default function RouteProgress() {
  const busy = useIsFetching() + useIsMutating() > 0;

  return (
    <div
      aria-hidden
      className={cn(
        'pointer-events-none fixed inset-x-0 top-0 z-[120] h-[3px] overflow-hidden transition-opacity duration-500',
        busy ? 'opacity-100' : 'opacity-0'
      )}
    >
      <div className="h-full w-1/3 animate-progress rounded-full bg-brand-gradient" />
    </div>
  );
}
