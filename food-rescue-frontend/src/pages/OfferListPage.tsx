import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { PackageOpen, RotateCcw, Search } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Skeleton } from '@/components/ui/skeleton';
import EmptyState from '@/components/common/EmptyState';
import PageHeader from '@/components/common/PageHeader';
import OfferCard from '@/components/offers/OfferCard';
import { offerApi } from '@/api/offerApi';
import { productApi } from '@/api/productApi';
import { userApi } from '@/api/userApi';
import { cn } from '@/lib/utils';
import type { OfferWithDetails } from '@/types/offer';

type Sort = 'soon' | 'discount' | 'price';

const SORTS: { value: Sort; label: string }[] = [
  { value: 'soon', label: 'Expire bientôt' },
  { value: 'discount', label: 'Meilleure remise' },
  { value: 'price', label: 'Prix croissant' },
];

function discountOf(o: OfferWithDetails): number {
  return o.originalPrice > 0 ? (o.originalPrice - o.discountedPrice) / o.originalPrice : 0;
}

export default function OfferListPage() {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState<string>('ALL');
  const [sort, setSort] = useState<Sort>('soon');

  const { data: offers = [], isLoading, error, refetch, isFetching } = useQuery({
    queryKey: ['offers', 'available'],
    queryFn: async (): Promise<OfferWithDetails[]> => {
      const list = await offerApi.getAvailableOffers();

      // Un seul appel par commerçant (et non un par offre)
      const merchantIds = [...new Set(list.map((o) => o.merchantId).filter(Boolean))];
      const merchants = new Map<string, OfferWithDetails['merchant']>();
      await Promise.all(
        merchantIds.map(async (id) => {
          try {
            // ⬇️ CORRIGÉ : String(id) pour satisfaire l'API qui attend un string (UUID)
            const p = await userApi.getProfileById(String(id));
            // ⬇️ CORRIGÉ : String(id) pour la clé du Map, et p.id as any si l'interface attend encore un number
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
            merchants.set(String(id), { id: p.id as any, firstName: p.firstName, lastName: p.lastName, city: p.city });
          } catch {
            // profil indisponible : l'offre reste affichée sans le nom du commerçant
          }
        })
      );

      return Promise.all(
        list.map(async (offer): Promise<OfferWithDetails> => {
          // offer-service renvoie déjà le produit : on ne le redemande que s'il manque
          let product = offer.product;
          if (!product && offer.productId) {
            // ⬇️ CORRIGÉ : String(offer.productId) pour satisfaire l'API qui attend un string
            const p = await productApi.getProductById(String(offer.productId)).catch(() => undefined);
            if (p) {
              product = {
                // eslint-disable-next-line @typescript-eslint/no-explicit-any
                id: p.id as any, // ⬅️ LA CORRECTION EST ICI : On force le type pour satisfaire l'interface
                name: p.name,
                category: p.category ?? null,
                description: p.description ?? null,
                imageUrl: p.imageUrl ?? null,
              };
            }
          }
          // ⬇️ CORRIGÉ : String(offer.merchantId) pour le Map.get()
          return { ...offer, product, merchant: merchants.get(String(offer.merchantId)) };
        })
      );
    },
    staleTime: 60_000,
  });

  // Seules les offres encore réservables sont proposées
  const bookable = useMemo(
    // eslint-disable-next-line react-hooks/purity -- la date courante est volontaire : on masque les offres déjà expirées
    () => offers.filter((o) => o.remainingQuantity > 0 && new Date(o.expiresAt).getTime() > Date.now()),
    [offers]
  );

  const categories = useMemo(
    () => [...new Set(bookable.map((o) => o.product?.category).filter((c): c is string => Boolean(c)))].sort(),
    [bookable]
  );

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = bookable.filter((o) => {
      if (category !== 'ALL' && o.product?.category !== category) return false;
      if (!q) return true;
      return (
        o.product?.name?.toLowerCase().includes(q) ||
        o.product?.category?.toLowerCase().includes(q) ||
        o.merchant?.firstName?.toLowerCase().includes(q) ||
        o.merchant?.lastName?.toLowerCase().includes(q) ||
        o.merchant?.city?.toLowerCase().includes(q) ||
        o.title?.toLowerCase().includes(q)
      );
    });
    return [...list].sort((a, b) => {
      if (sort === 'discount') return discountOf(b) - discountOf(a);
      if (sort === 'price') return a.discountedPrice - b.discountedPrice;
      return new Date(a.expiresAt).getTime() - new Date(b.expiresAt).getTime();
    });
  }, [bookable, search, category, sort]);

  return (
    <div className="space-y-8">
      <PageHeader title="Les paniers du moment" description="Surplus alimentaires à prix réduit, proposés par les commerçants près de chez vous." />

      <div className="space-y-4">
        <div className="flex flex-col gap-3 sm:flex-row">
          <div className="relative flex-1">
            <Search className="absolute left-4 top-1/2 size-5 -translate-y-1/2 text-muted-foreground" />
            <Input
              placeholder="Un produit, une catégorie, un commerce, une ville…"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              className="h-13 rounded-2xl border-2 bg-card pl-12 text-base shadow-sm"
              aria-label="Rechercher une offre"
            />
          </div>
          <select
            value={sort}
            onChange={(e) => setSort(e.target.value as Sort)}
            className="h-13 rounded-2xl border-2 bg-card px-4 text-sm font-medium shadow-sm outline-none focus:border-primary"
            aria-label="Trier les offres"
          >
            {SORTS.map((s) => (
              <option key={s.value} value={s.value}>
                {s.label}
              </option>
            ))}
          </select>
        </div>

        {categories.length > 0 && (
          <div className="flex gap-2 overflow-x-auto pb-1">
            {['ALL', ...categories].map((c) => (
              <button
                key={c}
                type="button"
                onClick={() => setCategory(c)}
                aria-pressed={category === c}
                className={cn(
                  'shrink-0 rounded-full border px-4 py-2 text-sm font-medium transition',
                  category === c ? 'border-primary bg-primary text-primary-foreground shadow-md shadow-primary/20' : 'bg-card hover:border-primary/40'
                )}
              >
                {c === 'ALL' ? 'Toutes' : c}
              </button>
            ))}
          </div>
        )}
      </div>

      {isLoading && (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {Array.from({ length: 8 }).map((_, i) => (
            <div key={i} className="surface overflow-hidden">
              <Skeleton className="aspect-[4/3] w-full rounded-none" />
              <div className="space-y-3 p-4">
                <Skeleton className="h-3 w-1/3" />
                <Skeleton className="h-5 w-3/4" />
                <Skeleton className="h-7 w-1/2" />
                <Skeleton className="h-2 w-full" />
              </div>
            </div>
          ))}
        </div>
      )}

      {error && !isLoading && (
        <EmptyState
          icon={PackageOpen}
          title="Impossible de charger les offres"
          description="Vérifiez votre connexion ou que le serveur est bien démarré, puis réessayez."
          action={
            <Button onClick={() => void refetch()} disabled={isFetching} className="btn-brand rounded-full px-6">
              <RotateCcw className="mr-2 size-4" />
              Réessayer
            </Button>
          }
        />
      )}

      {!isLoading && !error && filtered.length === 0 && (
        <EmptyState
          icon={PackageOpen}
          title={search || category !== 'ALL' ? 'Aucun résultat' : 'Aucune offre disponible'}
          description={
            search || category !== 'ALL'
              ? "Essayez d'autres mots-clés ou retirez le filtre de catégorie."
              : 'Revenez un peu plus tard : de nouveaux paniers arrivent régulièrement.'
          }
          action={
            (search || category !== 'ALL') && (
              <Button
                variant="outline"
                className="rounded-full"
                onClick={() => {
                  setSearch('');
                  setCategory('ALL');
                }}
              >
                Réinitialiser les filtres
              </Button>
            )
          }
        />
      )}

      {!isLoading && !error && filtered.length > 0 && (
        <>
          <p className="text-sm text-muted-foreground">
            {filtered.length} offre{filtered.length > 1 ? 's' : ''} disponible{filtered.length > 1 ? 's' : ''}
          </p>
          <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
            {filtered.map((offer, i) => (
              <OfferCard key={offer.id} offer={offer} index={i} />
            ))}
          </div>
        </>
      )}
    </div>
  );
}