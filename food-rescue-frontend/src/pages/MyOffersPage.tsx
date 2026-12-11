import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Ban, CheckCircle2, Pencil, Plus, Search, Tag, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Skeleton } from '@/components/ui/skeleton';
import ConfirmDialog from '@/components/common/ConfirmDialog';
import EmptyState from '@/components/common/EmptyState';
import FilterTabs from '@/components/common/FilterTabs';
import PageHeader from '@/components/common/PageHeader';
import OfferCard from '@/components/offers/OfferCard';
import OfferFormDialog from '@/components/offers/OfferFormDialog';
import { offerApi } from '@/api/offerApi';
import { getErrorMessage } from '@/lib/errors';
import { useAuthStore } from '@/store/authStore';
import type { OfferWithDetails } from '@/types/offer';

type Filter = 'ALL' | 'LIVE' | 'DRAFT' | 'SOLD_OUT' | 'ENDED';

const GROUPS: Record<Exclude<Filter, 'ALL'>, string[]> = {
  LIVE: ['AVAILABLE', 'PUBLISHED'],
  DRAFT: ['DRAFT'],
  SOLD_OUT: ['SOLD_OUT'],
  ENDED: ['CANCELLED', 'EXPIRED'],
};

type Pending = { type: 'cancel' | 'delete'; offer: OfferWithDetails } | null;

export default function MyOffersPage() {
  const [search, setSearch] = useState('');
  const [filter, setFilter] = useState<Filter>('ALL');
  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [selectedOffer, setSelectedOffer] = useState<OfferWithDetails | null>(null);
  const [pending, setPending] = useState<Pending>(null);

  const { id: userAuthId } = useAuthStore();
  const queryClient = useQueryClient();

  // 💡 Récupération directe de l'UUID sous forme de string
  const merchantId = userAuthId ? String(userAuthId) : '';

  // Récupération des offres du marchand
  const { data: offers = [], isLoading } = useQuery({
    queryKey: ['merchant-offers', merchantId],
    queryFn: () => offerApi.getOffersByMerchant(merchantId),
    enabled: !!merchantId,
  });

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['merchant-offers', merchantId] });
  const onError = (err: unknown) => toast.error(getErrorMessage(err, "L'opération a échoué."));

  // Publier une offre (DRAFT -> AVAILABLE)
  const publishMutation = useMutation({
    mutationFn: (id: number) => offerApi.publishOffer(id),
    onSuccess: async () => {
      toast.success('Offre publiée : elle est visible par les clients.');
      await refresh();
    },
    onError,
  });

  // Annuler une offre
  const cancelMutation = useMutation({
    mutationFn: (id: number) => offerApi.cancelOffer(id),
    onSuccess: async () => {
      toast.success('Offre annulée.');
      setPending(null);
      await refresh();
    },
    onError: (err: unknown) => {
      setPending(null);
      onError(err);
    },
  });

  // Supprimer définitivement une offre
  const deleteMutation = useMutation({
    mutationFn: (id: number) => offerApi.deleteOffer(id),
    onSuccess: async () => {
      toast.success('Offre supprimée.');
      setPending(null);
      await refresh();
    },
    onError: (err: unknown) => {
      setPending(null);
      onError(err);
    },
  });

  const searched = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return offers;
    return offers.filter(
      (o) =>
        o.product?.name?.toLowerCase().includes(q) ||
        o.title?.toLowerCase().includes(q) ||
        o.product?.description?.toLowerCase().includes(q) ||
        o.description?.toLowerCase().includes(q)
    );
  }, [offers, search]);

  const inGroup = (o: OfferWithDetails, f: Exclude<Filter, 'ALL'>) => GROUPS[f].includes(o.status);
  const filtered = filter === 'ALL' ? searched : searched.filter((o) => inGroup(o, filter));

  const openCreate = () => {
    setSelectedOffer(null);
    setIsDialogOpen(true);
  };

  return (
    <div className="space-y-8">
      <PageHeader
        title="Mes offres"
        description="Publiez vos surplus, suivez les stocks et gérez vos réductions."
        actions={
          <Button onClick={openCreate} className="btn-brand h-11 rounded-full px-6 font-semibold">
            <Plus className="mr-2 size-4" />
            Nouvelle offre
          </Button>
        }
      />

      <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
        <FilterTabs<Filter>
          value={filter}
          onChange={setFilter}
          tabs={[
            { value: 'ALL', label: 'Toutes', count: searched.length },
            { value: 'LIVE', label: 'En ligne', count: searched.filter((o) => inGroup(o, 'LIVE')).length },
            { value: 'DRAFT', label: 'Brouillons', count: searched.filter((o) => inGroup(o, 'DRAFT')).length },
            { value: 'SOLD_OUT', label: 'Épuisées', count: searched.filter((o) => inGroup(o, 'SOLD_OUT')).length },
            { value: 'ENDED', label: 'Terminées', count: searched.filter((o) => inGroup(o, 'ENDED')).length },
          ]}
        />
        <div className="relative w-full lg:max-w-xs">
          <Search className="absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder="Rechercher une offre…" value={search} onChange={(e) => setSearch(e.target.value)} className="h-11 rounded-full bg-card pl-10" />
        </div>
      </div>

      {isLoading && (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <div key={i} className="surface overflow-hidden">
              <Skeleton className="aspect-[4/3] w-full rounded-none" />
              <div className="space-y-3 p-4">
                <Skeleton className="h-5 w-3/4" />
                <Skeleton className="h-7 w-1/2" />
              </div>
            </div>
          ))}
        </div>
      )}

      {!isLoading && offers.length === 0 && (
        <EmptyState
          icon={Tag}
          title="Aucune offre pour le moment"
          description="Commencez par créer votre première offre à partir de votre catalogue de produits."
          action={
            <Button onClick={openCreate} className="btn-brand rounded-full px-6">
              <Plus className="mr-2 size-4" />
              Créer ma première offre
            </Button>
          }
        />
      )}

      {!isLoading && offers.length > 0 && filtered.length === 0 && (
        <EmptyState icon={Search} title="Aucune offre ne correspond" description="Essayez un autre filtre ou une autre recherche." />
      )}

      {!isLoading && filtered.length > 0 && (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
          {filtered.map((offer, i) => (
            <OfferCard
              key={offer.id}
              offer={offer}
              index={i}
              showStatus
              footer={
                <div className="flex items-center gap-2">
                  {offer.status === 'DRAFT' && (
                    <Button size="sm" className="btn-brand flex-1 rounded-full" onClick={() => publishMutation.mutate(offer.id)} disabled={publishMutation.isPending}>
                      <CheckCircle2 className="mr-1.5 size-3.5" />
                      Publier
                    </Button>
                  )}
                  {offer.status !== 'CANCELLED' && offer.status !== 'DRAFT' && (
                    <Button size="sm" variant="outline" className="flex-1 rounded-full text-destructive hover:bg-destructive/10 hover:text-destructive" onClick={() => setPending({ type: 'cancel', offer })}>
                      <Ban className="mr-1.5 size-3.5" />
                      Annuler
                    </Button>
                  )}
                  {offer.status === 'CANCELLED' && <span className="flex-1 text-center text-xs font-medium text-muted-foreground">Offre annulée</span>}
                  <Button
                    size="icon"
                    variant="outline"
                    className="size-9 rounded-full"
                    onClick={() => {
                      setSelectedOffer(offer);
                      setIsDialogOpen(true);
                    }}
                    title="Modifier l'offre"
                    aria-label="Modifier l'offre"
                  >
                    <Pencil className="size-3.5" />
                  </Button>
                  <Button
                    size="icon"
                    variant="outline"
                    className="size-9 rounded-full hover:border-destructive/40 hover:bg-destructive/10 hover:text-destructive"
                    onClick={() => setPending({ type: 'delete', offer })}
                    title="Supprimer l'offre"
                    aria-label="Supprimer l'offre"
                  >
                    <Trash2 className="size-3.5" />
                  </Button>
                </div>
              }
            />
          ))}
        </div>
      )}

      <OfferFormDialog open={isDialogOpen} onOpenChange={setIsDialogOpen} offerToEdit={selectedOffer} />

      <ConfirmDialog
        open={pending !== null}
        onOpenChange={(open) => !open && setPending(null)}
        title={pending?.type === 'delete' ? 'Supprimer cette offre ?' : 'Annuler cette offre ?'}
        description={
          pending?.type === 'delete'
            ? 'L\'offre sera supprimée définitivement. Les réservations déjà faites ne sont pas affectées.'
            : 'L\'offre ne sera plus visible par les clients.'
        }
        confirmLabel={pending?.type === 'delete' ? 'Supprimer' : "Annuler l'offre"}
        destructive
        loading={cancelMutation.isPending || deleteMutation.isPending}
        onConfirm={() => {
          if (!pending) return;
          if (pending.type === 'delete') deleteMutation.mutate(pending.offer.id);
          else cancelMutation.mutate(pending.offer.id);
        }}
      />
    </div>
  );
}
