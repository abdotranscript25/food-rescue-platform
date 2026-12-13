import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCircle, Clock, Eye, MapPin, Navigation, Package, Power, Store, Truck, WifiOff, X } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import EmptyState from '@/components/common/EmptyState';
import FilterTabs from '@/components/common/FilterTabs';
import PageHeader from '@/components/common/PageHeader';
import StatusBadge from '@/components/common/StatusBadge';
import DeliveryMap from '@/components/ui/DeliveryMap';
import { deliveryApi } from '@/api/deliveryApi';
import { userApi } from '@/api/userApi';
import { DeliveryStatus } from '@/types/delivery';
import type { Delivery } from '@/types/delivery';
import { getErrorMessage } from '@/lib/errors';
import { formatMAD } from '@/lib/format';
import { stagger } from '@/lib/motion';
import { cn } from '@/lib/utils';
import { useAuthStore } from '@/store/authStore';

type Tab = 'MINE' | 'AVAILABLE';

// Amélioration de la fonction pour gérer les doublons (ex: Marrakech, Marrakech)
const formatAddress = (address?: string) => {
  if (!address) return 'Adresse non spécifiée';
  const parts = address.split(',').map((p) => p.trim()).filter(Boolean);
  return [...new Set(parts)].join(', ');
};

const isToday = (iso?: string) => (iso ? new Date(iso).toDateString() === new Date().toDateString() : false);

function RouteMap({ delivery, className }: { delivery: Delivery; className?: string }) {
  return (
    <DeliveryMap
      pickupLat={delivery.pickupLatitude ?? undefined}
      pickupLng={delivery.pickupLongitude ?? undefined}
      deliveryLat={delivery.deliveryLatitude ?? undefined}
      deliveryLng={delivery.deliveryLongitude ?? undefined}
      className={className}
    />
  );
}

interface CardProps {
  delivery: Delivery;
  mode: Tab;
  index: number;
  loading: boolean;
  onOpen: (d: Delivery) => void;
  onAccept: (id: number) => void;
  onStatus: (id: number, status: DeliveryStatus) => void;
}

function DeliveryCard({ delivery, mode, index, loading, onOpen, onAccept, onStatus }: CardProps) {
  return (
    <article className="surface surface-lift reveal flex flex-col overflow-hidden" style={stagger(index)}>
      <div className={cn('h-1.5 w-full', mode === 'AVAILABLE' ? 'bg-primary' : delivery.status === DeliveryStatus.ASSIGNED ? 'bg-violet-500' : 'bg-sky-500')} />
      <div className="flex flex-1 flex-col gap-4 p-5">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h3 className="font-display text-lg font-semibold">{mode === 'MINE' ? `Commande n° ${delivery.reservationId}` : `Course n° ${delivery.id}`}</h3>
            {mode === 'MINE' && <StatusBadge kind="delivery" status={delivery.status} className="mt-1.5" />}
          </div>
          <span className="rounded-full bg-primary/12 px-3 py-1 font-display text-sm font-bold text-primary">{formatMAD(delivery.deliveryFee)}</span>
        </div>

        <ol className="relative space-y-4 pl-7 before:absolute before:bottom-2 before:left-[0.6rem] before:top-2 before:w-px before:bg-border">
          <li className="relative">
            <span className="absolute -left-7 top-0.5 grid size-5 place-items-center rounded-full bg-violet-500/15 text-violet-600 dark:text-violet-300">
              <Store className="size-3" />
            </span>
            <p className="text-xs text-muted-foreground">Retrait</p>
            <p className="text-sm font-medium">{formatAddress(delivery.pickupAddress)}</p>
          </li>
          <li className="relative">
            <span className="absolute -left-7 top-0.5 grid size-5 place-items-center rounded-full bg-primary/15 text-primary">
              <MapPin className="size-3" />
            </span>
            <p className="text-xs text-muted-foreground">Livraison</p>
            <p className="text-sm font-medium">{formatAddress(delivery.deliveryAddress)}</p>
          </li>
        </ol>

        {mode === 'AVAILABLE' && (
          <p className="rounded-xl bg-muted px-3 py-2 text-xs text-muted-foreground">
            Zone approximative : l'adresse exacte du client est communiquée après l'acceptation de la course.
          </p>
        )}

        <button type="button" onClick={() => onOpen(delivery)} className="group relative overflow-hidden rounded-2xl text-left" aria-label="Agrandir l'itinéraire">
          <RouteMap delivery={delivery} className="h-32" />
          <span className="absolute inset-x-0 bottom-0 flex items-center justify-center gap-1.5 bg-gradient-to-t from-black/55 to-transparent py-2 text-xs font-semibold text-white opacity-0 transition-opacity group-hover:opacity-100">
            <Eye className="size-3.5" /> Voir l'itinéraire
          </span>
        </button>

        {mode === 'AVAILABLE' && (
          <Button className="btn-brand mt-auto h-11 w-full rounded-full font-semibold" disabled={loading} onClick={() => onAccept(delivery.id)}>
            {loading && <LeafSpinner className="mr-2" />}
            Accepter cette course
          </Button>
        )}
        {mode === 'MINE' && delivery.status === DeliveryStatus.ASSIGNED && (
          <Button className="mt-auto h-11 w-full rounded-full bg-sky-600 font-semibold text-white hover:bg-sky-700" disabled={loading} onClick={() => onStatus(delivery.id, DeliveryStatus.PICKED_UP)}>
            {loading ? <LeafSpinner className="mr-2" /> : <Clock className="mr-2 size-4" />}
            J'ai récupéré le colis
          </Button>
        )}
        {mode === 'MINE' && delivery.status === DeliveryStatus.PICKED_UP && (
          <Button className="btn-brand mt-auto h-11 w-full rounded-full font-semibold" disabled={loading} onClick={() => onStatus(delivery.id, DeliveryStatus.DELIVERED)}>
            {loading ? <LeafSpinner className="mr-2" /> : <CheckCircle className="mr-2 size-4" />}
            Marquer comme livrée
          </Button>
        )}
      </div>
    </article>
  );
}

export default function DriverDeliveriesPage() {
  const queryClient = useQueryClient();
  const { id } = useAuthStore();
  const userId = id ? String(id) : null;

  const [tab, setTab] = useState<Tab | null>(null);
  const [selectedDelivery, setSelectedDelivery] = useState<Delivery | null>(null);

  // Les listes se rafraîchissent toutes les 15 secondes : les nouvelles courses apparaissent sans recharger la page
  const { data: available = [], isLoading: loadingAvailable } = useQuery({
    queryKey: ['deliveries', 'available'],
    queryFn: deliveryApi.getAvailableDeliveries,
    refetchInterval: 15_000,
  });
  const { data: all = [], isLoading: loadingMine } = useQuery({
    queryKey: ['deliveries', 'mine'],
    queryFn: deliveryApi.getDriverDeliveries,
    refetchInterval: 15_000,
  });
  const { data: profile } = useQuery({
    queryKey: ['profile', userId],
    queryFn: () => userApi.getProfileById(userId as string),
    enabled: !!userId,
    retry: false,
  });

  const mine = all.filter((d) => d.status !== DeliveryStatus.DELIVERED && d.status !== DeliveryStatus.CANCELLED);
  const deliveredToday = all.filter((d) => d.status === DeliveryStatus.DELIVERED && isToday(d.deliveredAt));
  const earningsToday = deliveredToday.reduce((acc, d) => acc + (d.deliveryFee || 0), 0);
  const activeTab: Tab = tab ?? (mine.length > 0 ? 'MINE' : 'AVAILABLE');
  const isOnline = profile ? Boolean(profile.isAvailable) : true;

  // Fermeture de la fenêtre de détail avec la touche Échap
  useEffect(() => {
    if (!selectedDelivery) return;
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setSelectedDelivery(null);
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [selectedDelivery]);

  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ['deliveries'] });
    await queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const acceptMutation = useMutation({
    mutationFn: (deliveryId: number) => deliveryApi.acceptDelivery(deliveryId),
    onSuccess: async () => {
      toast.success('Course acceptée. Bonne route !');
      setSelectedDelivery(null);
      setTab('MINE');
      await refresh();
    },
    onError: async (err: unknown) => {
      // Ex. 409 : « Cette livraison a déjà été prise en charge. »
      toast.error(getErrorMessage(err, "Erreur lors de l'acceptation de la course."));
      setSelectedDelivery(null);
      await refresh();
    },
  });

  const statusMutation = useMutation({
    mutationFn: ({ deliveryId, status }: { deliveryId: number; status: DeliveryStatus }) => deliveryApi.updateStatus(deliveryId, status),
    onSuccess: async (_data, vars) => {
      toast.success(vars.status === DeliveryStatus.DELIVERED ? 'Livraison terminée, bravo !' : 'Colis récupéré.');
      setSelectedDelivery(null);
      await refresh();
    },
    onError: (err: unknown) => toast.error(getErrorMessage(err, 'Erreur lors de la mise à jour du statut.')),
  });

  const goOnline = useMutation({
    mutationFn: () => userApi.updateProfile(userId as string, { isAvailable: true }),
    onSuccess: async () => {
      toast.success('Vous êtes en ligne.');
      await queryClient.invalidateQueries({ queryKey: ['profile', userId] });
    },
    onError: (err: unknown) => toast.error(getErrorMessage(err, 'Impossible de changer votre statut.')),
  });

  const loadingId = acceptMutation.isPending ? acceptMutation.variables : statusMutation.isPending ? statusMutation.variables?.deliveryId : null;
  const isLoading = loadingAvailable || loadingMine;

  const renderList = (list: Delivery[], mode: Tab) => (
    <div className="grid grid-cols-1 gap-5 md:grid-cols-2 xl:grid-cols-3">
      {list.map((d, i) => (
        <DeliveryCard
          key={d.id}
          delivery={d}
          mode={mode}
          index={i}
          loading={loadingId === d.id}
          onOpen={setSelectedDelivery}
          onAccept={(deliveryId) => acceptMutation.mutate(deliveryId)}
          onStatus={(deliveryId, status) => statusMutation.mutate({ deliveryId, status })}
        />
      ))}
    </div>
  );

  return (
    <div className="space-y-8">
      <PageHeader title="Centre de livraison" description="Acceptez de nouvelles courses et suivez vos livraisons en cours." />

      <section className="grid gap-4 sm:grid-cols-3">
        {[
          { label: 'Gains du jour', value: formatMAD(earningsToday), icon: Navigation },
          { label: 'Livrées aujourd\'hui', value: String(deliveredToday.length), icon: CheckCircle },
          { label: 'Courses en cours', value: String(mine.length), icon: Truck },
        ].map(({ label, value, icon: Icon }) => (
          <div key={label} className="surface flex items-center gap-4 p-5">
            <span className="grid size-11 shrink-0 place-items-center rounded-2xl bg-accent text-primary">
              <Icon className="size-5" />
            </span>
            <div>
              <p className="text-xs text-muted-foreground">{label}</p>
              <p className="font-display text-2xl font-bold">{value}</p>
            </div>
          </div>
        ))}
      </section>

      {!isOnline && (
        <div className="surface flex flex-col gap-3 border-citrus/40 bg-citrus/8 p-4 sm:flex-row sm:items-center sm:justify-between">
          <p className="flex items-center gap-2.5 text-sm">
            <WifiOff className="size-4 shrink-0 text-citrus" />
            Vous êtes hors ligne : passez en ligne pour pouvoir accepter des courses.
          </p>
          <Button size="sm" className="btn-brand rounded-full" onClick={() => goOnline.mutate()} disabled={goOnline.isPending}>
            {goOnline.isPending ? <LeafSpinner className="mr-2" /> : <Power className="mr-2 size-4" />}
            Passer en ligne
          </Button>
        </div>
      )}

      <FilterTabs<Tab>
        value={activeTab}
        onChange={setTab}
        tabs={[
          { value: 'MINE', label: 'Mes courses', count: mine.length },
          { value: 'AVAILABLE', label: 'Disponibles', count: available.length },
        ]}
      />

      {isLoading ? (
        <div className="grid grid-cols-1 gap-5 md:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <Skeleton key={i} className="h-80 rounded-3xl" />
          ))}
        </div>
      ) : activeTab === 'MINE' ? (
        mine.length === 0 ? (
          <EmptyState icon={Package} title="Aucune course en cours" description="Acceptez une course dans l'onglet « Disponibles » pour commencer à livrer." />
        ) : (
          renderList(mine, 'MINE')
        )
      ) : available.length === 0 ? (
        <EmptyState icon={Navigation} title="Aucune nouvelle course pour le moment" description="Restez en ligne : de nouvelles commandes arrivent régulièrement." />
      ) : (
        renderList(available, 'AVAILABLE')
      )}

      {selectedDelivery && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Détails de la course"
          className="fixed inset-0 z-[100] flex items-end justify-center bg-black/60 p-0 backdrop-blur-sm animate-in fade-in duration-200 sm:items-center sm:p-6"
          onClick={() => setSelectedDelivery(null)}
        >
          <div className="flex max-h-[92vh] w-full max-w-4xl flex-col overflow-hidden rounded-t-3xl bg-card shadow-2xl animate-in slide-in-from-bottom-6 duration-300 sm:rounded-3xl" onClick={(e) => e.stopPropagation()}>
            <div className="flex items-center justify-between border-b p-5">
              <div>
                <h2 className="font-display text-2xl font-bold">Détails de la course</h2>
                <p className="text-sm text-muted-foreground">Commande n° {selectedDelivery.reservationId}</p>
              </div>
              <button onClick={() => setSelectedDelivery(null)} className="rounded-full p-2 text-muted-foreground transition hover:bg-muted" aria-label="Fermer">
                <X className="size-5" />
              </button>
            </div>

            <div className="space-y-5 overflow-y-auto p-5">
              <RouteMap delivery={selectedDelivery} className="h-[340px]" />
              <div className="grid gap-4 md:grid-cols-2">
                <div className="rounded-2xl bg-violet-500/10 p-4">
                  <p className="mb-1.5 flex items-center gap-2 font-semibold text-violet-700 dark:text-violet-300">
                    <Store className="size-4" /> Point de retrait
                  </p>
                  <p className="text-sm">{formatAddress(selectedDelivery.pickupAddress)}</p>
                </div>
                <div className="rounded-2xl bg-primary/10 p-4">
                  <p className="mb-1.5 flex items-center gap-2 font-semibold text-primary">
                    <MapPin className="size-4" /> Point de livraison
                  </p>
                  <p className="text-sm">{formatAddress(selectedDelivery.deliveryAddress)}</p>
                </div>
              </div>
            </div>

            <div className="flex items-center justify-between gap-4 border-t bg-muted/40 p-5">
              <div>
                <p className="text-xs text-muted-foreground">Gain estimé</p>
                <p className="font-display text-2xl font-bold text-primary">{formatMAD(selectedDelivery.deliveryFee)}</p>
              </div>
              {selectedDelivery.status === DeliveryStatus.PENDING && (
                <Button className="btn-brand h-11 rounded-full px-8 font-semibold" onClick={() => acceptMutation.mutate(selectedDelivery.id)} disabled={loadingId === selectedDelivery.id}>
                  {loadingId === selectedDelivery.id && <LeafSpinner className="mr-2" />}
                  Accepter la course
                </Button>
              )}
              {selectedDelivery.status === DeliveryStatus.ASSIGNED && (
                <Button className="h-11 rounded-full bg-sky-600 px-8 font-semibold text-white hover:bg-sky-700" onClick={() => statusMutation.mutate({ deliveryId: selectedDelivery.id, status: DeliveryStatus.PICKED_UP })} disabled={loadingId === selectedDelivery.id}>
                  {loadingId === selectedDelivery.id ? <LeafSpinner className="mr-2" /> : <Clock className="mr-2 size-4" />}
                  J'ai récupéré le colis
                </Button>
              )}
              {selectedDelivery.status === DeliveryStatus.PICKED_UP && (
                <Button className="btn-brand h-11 rounded-full px-8 font-semibold" onClick={() => statusMutation.mutate({ deliveryId: selectedDelivery.id, status: DeliveryStatus.DELIVERED })} disabled={loadingId === selectedDelivery.id}>
                  {loadingId === selectedDelivery.id ? <LeafSpinner className="mr-2" /> : <CheckCircle className="mr-2 size-4" />}
                  Marquer comme livrée
                </Button>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
