import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Ban, CalendarCheck, Check, Search, ShoppingBag, Star, Store, Truck } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Skeleton } from '@/components/ui/skeleton';
import { ReviewSection } from '@/components/ui/ReviewSection';
import ConfirmDialog from '@/components/common/ConfirmDialog';
import EmptyState from '@/components/common/EmptyState';
import FilterTabs from '@/components/common/FilterTabs';
import PageHeader from '@/components/common/PageHeader';
import StatusBadge from '@/components/common/StatusBadge';
import { reservationApi } from '@/api/reservationApi';
import { offerApi } from '@/api/offerApi';
import { deliveryApi } from '@/api/deliveryApi';
import { userApi } from '@/api/userApi';
import { DeliveryStatus } from '@/types/delivery';
import type { Reservation } from '@/types/reservation';
import { getErrorMessage } from '@/lib/errors';
import { formatDateTime, formatMAD, resolveImageUrl } from '@/lib/format';
import { stagger } from '@/lib/motion';
import { cn } from '@/lib/utils';
import { useAuthStore } from '@/store/authStore';

type Filter = 'ALL' | 'ACTIVE' | 'DONE' | 'CANCELLED';

const DELIVERY_STEPS = [
  { status: DeliveryStatus.PENDING, label: 'Recherche' },
  { status: DeliveryStatus.ASSIGNED, label: 'En route' },
  { status: DeliveryStatus.PICKED_UP, label: 'Récupérée' },
  { status: DeliveryStatus.DELIVERED, label: 'Livrée' },
];

function ReservationTicket({
  reservation,
  consumerId,
  index,
  onCancel,
}: {
  reservation: Reservation;
  consumerId: string;
  index: number;
  onCancel: (id: number) => void;
}) {
  const [showReview, setShowReview] = useState(false);
  const status = reservation.status?.toUpperCase();

  // L'offre est déjà jointe à la réservation par le serveur : on ne la redemande que si elle manque
  const { data: fetchedOffer } = useQuery({
    queryKey: ['offer', reservation.offerId],
    queryFn: () => offerApi.getOfferById(reservation.offerId),
    enabled: !reservation.offer && !!reservation.offerId,
    retry: false,
  });

  const title = fetchedOffer?.product?.name ?? reservation.offer?.title ?? fetchedOffer?.title ?? `Panier n° ${reservation.offerId}`;
  const image = resolveImageUrl(fetchedOffer?.product?.imageUrl ?? reservation.offer?.imageUrl ?? fetchedOffer?.imageUrl);
  const merchantId = reservation.offer?.merchantId ?? fetchedOffer?.merchantId;

  // Un même commerçant n'est demandé qu'une fois (cache partagé entre les cartes)
  const { data: merchant } = useQuery({
    queryKey: ['merchant', merchantId],
    queryFn: () => userApi.getProfileById(String(merchantId)),
    enabled: !!merchantId,
    retry: false,
  });

  // Suivi de livraison : actualisé automatiquement tant que la commande est confirmée
  const { data: delivery } = useQuery({
    queryKey: ['delivery', reservation.id],
    queryFn: () => deliveryApi.getDeliveryByReservationId(reservation.id),
    enabled: !!reservation.id && status === 'CONFIRMED',
    refetchInterval: 20_000,
    retry: false,
  });

  const stepIndex = delivery ? DELIVERY_STEPS.findIndex((s) => s.status === delivery.status) : -1;
  const deliveryStarted = delivery && delivery.status !== DeliveryStatus.PENDING && delivery.status !== DeliveryStatus.CANCELLED;
  const canCancel = (status === 'PENDING' || status === 'CONFIRMED') && !deliveryStarted;
  const isCompleted = status === 'COMPLETED' || status === 'DELIVERED' || status === 'VALIDATED';

  return (
    <article className="surface ticket reveal overflow-hidden" style={stagger(index)}>
      <div className="md:flex">
        <div className="flex flex-1 flex-col gap-4 p-5 sm:flex-row">
          <div className="relative h-32 w-full shrink-0 overflow-hidden rounded-2xl bg-muted sm:h-28 sm:w-36">
            {image ? (
              <img src={image} alt={title} className="size-full object-cover" loading="lazy" />
            ) : (
              <div className="grid size-full place-items-center bg-gradient-to-br from-accent to-mint text-primary/60">
                <ShoppingBag className="size-8" />
              </div>
            )}
          </div>

          <div className="min-w-0 flex-1 space-y-2">
            <p className="text-xs text-muted-foreground">Réservation n° {reservation.id}</p>
            <h3 className="font-display text-xl font-semibold">{title}</h3>
            {merchant && (
              <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
                <Store className="size-3.5" />
                {merchant.firstName} {merchant.lastName}
              </p>
            )}
            <p className="text-xs text-muted-foreground">
              {reservation.quantity} unité{reservation.quantity > 1 ? 's' : ''} · réservée le {formatDateTime(reservation.reservationDate)}
            </p>

            {delivery && delivery.status !== DeliveryStatus.CANCELLED && (
              <ol className="flex items-center gap-1.5 pt-2" aria-label="Suivi de livraison">
                {DELIVERY_STEPS.map((step, i) => (
                  <li key={step.status} className="flex flex-1 flex-col gap-1">
                    <span className={cn('h-1.5 rounded-full transition-colors', i <= stepIndex ? 'bg-primary' : 'bg-muted')} />
                    <span className={cn('text-[11px]', i === stepIndex ? 'font-semibold text-primary' : 'text-muted-foreground')}>{step.label}</span>
                  </li>
                ))}
              </ol>
            )}
          </div>
        </div>

        <div className="ticket-stub flex flex-row items-center justify-between gap-3 p-5 md:flex-col md:items-stretch md:justify-center">
          <div className="space-y-2 md:text-center">
            <StatusBadge kind="reservation" status={reservation.status} />
            <p className="font-display text-2xl font-bold text-primary">{formatMAD(reservation.totalPrice)}</p>
          </div>

          <div className="flex flex-col gap-2">
            {status === 'PENDING' && (
              <p className="text-xs text-muted-foreground md:text-center">Libérée automatiquement si elle n'est pas payée.</p>
            )}
            {deliveryStarted && status === 'CONFIRMED' && (
              <p className="flex items-center gap-1.5 text-xs text-primary md:justify-center">
                <Truck className="size-3.5" /> Livraison en cours
              </p>
            )}
            {canCancel && (
              <Button variant="outline" size="sm" className="rounded-full text-destructive hover:bg-destructive/10 hover:text-destructive" onClick={() => onCancel(reservation.id)}>
                <Ban className="mr-1.5 size-3.5" />
                Annuler
              </Button>
            )}
            {isCompleted && merchantId && (
              <Button size="sm" className="rounded-full bg-citrus text-white hover:bg-citrus/90" onClick={() => setShowReview((v) => !v)}>
                <Star className="mr-1.5 size-3.5 fill-current" />
                {showReview ? "Fermer l'avis" : 'Noter'}
              </Button>
            )}
          </div>
        </div>
      </div>

      {isCompleted && merchantId && showReview && (
        <div className="border-t bg-muted/40 p-5">
          <ReviewSection merchantId={merchantId} clientId={consumerId} canReview />
        </div>
      )}
    </article>
  );
}

export default function MyReservationsPage() {
  const [search, setSearch] = useState('');
  const [filter, setFilter] = useState<Filter>('ALL');
  const [cancelId, setCancelId] = useState<number | null>(null);

  const authId = useAuthStore((state) => state.id);
  const queryClient = useQueryClient();

  // 💡 Récupération directe de l'UUID sous forme de string
  const consumerId = authId ? String(authId) : '';

  const { data: reservations = [], isLoading } = useQuery({
    queryKey: ['my-reservations', consumerId],
    queryFn: () => reservationApi.getReservationsByUser(consumerId),
    enabled: !!consumerId,
    refetchInterval: 30_000,
  });

  const cancelMutation = useMutation({
    mutationFn: (id: number) => reservationApi.cancelReservation(id),
    onSuccess: async () => {
      toast.success('Réservation annulée. Le panier est de nouveau disponible.');
      setCancelId(null);
      await queryClient.invalidateQueries({ queryKey: ['my-reservations', consumerId] });
      await queryClient.invalidateQueries({ queryKey: ['offers'] });
    },
    onError: (error: unknown) => {
      setCancelId(null);
      toast.error(getErrorMessage(error, "Erreur lors de l'annulation de la réservation."));
    },
  });

  const sorted = useMemo(
    () => [...reservations].sort((a, b) => new Date(b.reservationDate).getTime() - new Date(a.reservationDate).getTime()),
    [reservations]
  );

  const groupOf = (status: string): Filter => {
    const s = status?.toUpperCase();
    if (s === 'PENDING' || s === 'CONFIRMED') return 'ACTIVE';
    if (s === 'COMPLETED' || s === 'DELIVERED' || s === 'VALIDATED') return 'DONE';
    return 'CANCELLED';
  };

  const counts = {
    ALL: sorted.length,
    ACTIVE: sorted.filter((r) => groupOf(r.status) === 'ACTIVE').length,
    DONE: sorted.filter((r) => groupOf(r.status) === 'DONE').length,
    CANCELLED: sorted.filter((r) => groupOf(r.status) === 'CANCELLED').length,
  };

  const filtered = sorted.filter((r) => {
    if (filter !== 'ALL' && groupOf(r.status) !== filter) return false;
    const q = search.trim().toLowerCase();
    return !q || String(r.id).includes(q) || r.offer?.title?.toLowerCase().includes(q);
  });

  return (
    <div className="space-y-8">
      <PageHeader title="Mes réservations" description="Suivez vos paniers, vos retraits et vos livraisons en temps réel." />

      <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
        <FilterTabs<Filter>
          value={filter}
          onChange={setFilter}
          tabs={[
            { value: 'ALL', label: 'Toutes', count: counts.ALL },
            { value: 'ACTIVE', label: 'En cours', count: counts.ACTIVE },
            { value: 'DONE', label: 'Terminées', count: counts.DONE },
            { value: 'CANCELLED', label: 'Annulées', count: counts.CANCELLED },
          ]}
        />
        <div className="relative w-full lg:max-w-xs">
          <Search className="absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder="Rechercher un panier…" value={search} onChange={(e) => setSearch(e.target.value)} className="h-11 rounded-full bg-card pl-10" />
        </div>
      </div>

      {isLoading && (
        <div className="space-y-4">
          {Array.from({ length: 3 }).map((_, i) => (
            <div key={i} className="surface flex gap-4 p-5">
              <Skeleton className="h-28 w-36 rounded-2xl" />
              <div className="flex-1 space-y-3">
                <Skeleton className="h-3 w-24" />
                <Skeleton className="h-6 w-2/3" />
                <Skeleton className="h-3 w-1/2" />
              </div>
            </div>
          ))}
        </div>
      )}

      {!isLoading && filtered.length === 0 && (
        <EmptyState
          icon={CalendarCheck}
          title={counts.ALL === 0 ? 'Aucune réservation pour le moment' : 'Aucune réservation dans cette catégorie'}
          description={counts.ALL === 0 ? "Vous n'avez pas encore sauvé de panier. Parcourez les offres pour commencer !" : 'Changez de filtre pour voir vos autres réservations.'}
        />
      )}

      {!isLoading && filtered.length > 0 && (
        <div className="space-y-4">
          {filtered.map((reservation, i) => (
            <ReservationTicket key={reservation.id} reservation={reservation} consumerId={consumerId} index={i} onCancel={setCancelId} />
          ))}
        </div>
      )}

      <ConfirmDialog
        open={cancelId !== null}
        onOpenChange={(open) => !open && setCancelId(null)}
        title="Annuler cette réservation ?"
        description="Le panier sera remis en vente. Cette action est définitive."
        confirmLabel="Oui, annuler"
        cancelLabel="Conserver"
        destructive
        loading={cancelMutation.isPending}
        onConfirm={() => cancelId !== null && cancelMutation.mutate(cancelId)}
      />
    </div>
  );
}