import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarCheck, CheckCircle2, Clock, ShoppingBag } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import ConfirmDialog from '@/components/common/ConfirmDialog';
import EmptyState from '@/components/common/EmptyState';
import FilterTabs from '@/components/common/FilterTabs';
import PageHeader from '@/components/common/PageHeader';
import StatusBadge from '@/components/common/StatusBadge';
import { reservationApi } from '@/api/reservationApi';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import { formatDateTime, formatMAD, initials } from '@/lib/format';
import { stagger } from '@/lib/motion';
import { useAuthStore } from '@/store/authStore';

type Filter = 'TODO' | 'PENDING' | 'DONE' | 'CANCELLED';

const GROUPS: Record<Filter, string[]> = {
  TODO: ['CONFIRMED'],
  PENDING: ['PENDING'],
  DONE: ['COMPLETED'],
  CANCELLED: ['CANCELLED', 'EXPIRED'],
};

export default function MerchantReservationsPage() {
  const merchantIdFromStore = useAuthStore((state) => state.id);
  const queryClient = useQueryClient();

  // Utilisation directe du GUID sous forme de String
  const merchantId = merchantIdFromStore ? String(merchantIdFromStore) : null;

  const [filter, setFilter] = useState<Filter>('TODO');
  const [toComplete, setToComplete] = useState<number | null>(null);

  // « Temps réel » : la liste se rafraîchit toute seule toutes les 20 secondes
  const { data: reservations = [], isLoading, error } = useQuery({
    queryKey: ['merchant-reservations', merchantId],
    queryFn: async () => {
      try {
        return await reservationApi.getReservationsByMerchant(merchantId as string);
      } catch (err) {
        if (getErrorStatus(err) === 404) return [];
        throw err;
      }
    },
    enabled: !!merchantId,
    refetchInterval: 20_000,
  });

  const completeMutation = useMutation({
    mutationFn: (id: number) => reservationApi.completeReservation(id),
    onSuccess: async () => {
      toast.success('Retrait validé. Merci !');
      setToComplete(null);
      await queryClient.invalidateQueries({ queryKey: ['merchant-reservations', merchantId] });
    },
    onError: (err: unknown) => {
      setToComplete(null);
      toast.error(getErrorMessage(err, 'Erreur lors de la validation du retrait.'));
    },
  });

  const sorted = [...reservations].sort((a, b) => new Date(b.reservationDate).getTime() - new Date(a.reservationDate).getTime());
  const inGroup = (status: string, group: Filter) => GROUPS[group].includes(status?.toUpperCase());
  const visible = sorted.filter((r) => inGroup(r.status, filter));

  const errorStatus = getErrorStatus(error);

  return (
    <div className="space-y-8">
      <PageHeader title="Réservations clients" description="Les paniers réservés sur vos offres. Validez les retraits en boutique au fil de l'eau." />

      <FilterTabs<Filter>
        value={filter}
        onChange={setFilter}
        tabs={[
          { value: 'TODO', label: 'À remettre', count: sorted.filter((r) => inGroup(r.status, 'TODO')).length },
          { value: 'PENDING', label: 'En attente de paiement', count: sorted.filter((r) => inGroup(r.status, 'PENDING')).length },
          { value: 'DONE', label: 'Terminées', count: sorted.filter((r) => inGroup(r.status, 'DONE')).length },
          { value: 'CANCELLED', label: 'Annulées', count: sorted.filter((r) => inGroup(r.status, 'CANCELLED')).length },
        ]}
      />

      {isLoading && (
        <div className="space-y-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <Skeleton key={i} className="h-24 w-full rounded-3xl" />
          ))}
        </div>
      )}

      {error && !isLoading && (
        <EmptyState
          icon={ShoppingBag}
          title="Impossible de charger les réservations"
          description={errorStatus === 403 ? 'Accès refusé : connectez-vous avec un compte commerçant.' : 'Le serveur ne répond pas. Réessayez dans un instant.'}
        />
      )}

      {!isLoading && !error && visible.length === 0 && (
        <EmptyState
          icon={CalendarCheck}
          title={filter === 'TODO' ? 'Aucun panier à remettre' : 'Rien à afficher ici'}
          description="Dès qu'un client réservera l'un de vos paniers, sa commande apparaîtra ici automatiquement."
        />
      )}

      {!isLoading && !error && visible.length > 0 && (
        <ul className="space-y-3">
          {visible.map((res, i) => {
            const name = res.consumer ? `${res.consumer.firstName ?? ''} ${res.consumer.lastName ?? ''}`.trim() : '';
            return (
              <li key={res.id} className="surface reveal flex flex-col gap-4 p-5 sm:flex-row sm:items-center" style={stagger(i)}>
                <span className="grid size-12 shrink-0 place-items-center rounded-full bg-brand-gradient font-display text-lg font-bold text-white">
                  {initials(res.consumer?.firstName, res.consumer?.lastName)}
                </span>

                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-display text-lg font-semibold">Réservation n° {res.id}</span>
                    <StatusBadge kind="reservation" status={res.status} />
                  </div>
                  <p className="text-sm font-medium text-primary">
                    {res.offer?.title || 'Panier anti-gaspi'}
                    <span className="font-normal text-muted-foreground"> · {res.quantity} unité{res.quantity > 1 ? 's' : ''}</span>
                  </p>
                  <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
                    <span>Client : {name || 'Client'}</span>
                    <span className="flex items-center gap-1">
                      <Clock className="size-3" /> {formatDateTime(res.reservationDate)}
                    </span>
                  </p>
                </div>

                <div className="flex items-center justify-between gap-4 sm:flex-col sm:items-end">
                  <p className="font-display text-xl font-bold">{formatMAD(res.totalPrice)}</p>
                  {res.status === 'CONFIRMED' && (
                    <Button onClick={() => setToComplete(res.id)} size="sm" className="btn-brand rounded-full px-4">
                      <CheckCircle2 className="mr-1.5 size-4" />
                      Valider le retrait
                    </Button>
                  )}
                  {res.status === 'PENDING' && <span className="text-xs text-muted-foreground">Le client n'a pas encore payé</span>}
                  {res.status === 'COMPLETED' && (
                    <span className="flex items-center gap-1 text-xs font-semibold text-primary">
                      <CheckCircle2 className="size-4" /> Retiré
                    </span>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}

      <ConfirmDialog
        open={toComplete !== null}
        onOpenChange={(open) => !open && setToComplete(null)}
        title="Valider le retrait ?"
        description="Confirmez que le client a bien récupéré son panier. Cette action est définitive."
        confirmLabel="Oui, valider"
        loading={completeMutation.isPending}
        onConfirm={() => toComplete !== null && completeMutation.mutate(toComplete)}
      />
    </div>
  );
}
