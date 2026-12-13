import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ArrowLeft, MapPin, Phone, Search, Store } from 'lucide-react';
import { Input } from '@/components/ui/input';
import { Skeleton } from '@/components/ui/skeleton';
import { ReviewSection } from '@/components/ui/ReviewSection';
import EmptyState from '@/components/common/EmptyState';
import FilterTabs from '@/components/common/FilterTabs';
import PageHeader from '@/components/common/PageHeader';
import StarRating from '@/components/common/StarRating';
import OfferCard from '@/components/offers/OfferCard';
import { merchantApi } from '@/api/merchantApi';
import { initials } from '@/lib/format';
import { stagger } from '@/lib/motion';
import type { UserProfile } from '@/types/user';

type Tab = 'OFFERS' | 'REVIEWS';

export function MerchantsPage() {
  const [selected, setSelected] = useState<UserProfile | null>(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [city, setCity] = useState('ALL');
  const [tab, setTab] = useState<Tab>('OFFERS');

  // Vue publique des commerçants : nom, ville, adresse de la boutique (jamais l'e-mail)
  const { data: merchants = [], isLoading } = useQuery({
    queryKey: ['merchants'],
    queryFn: merchantApi.getAllProfiles,
    staleTime: 60_000,
  });

  const cities = useMemo(() => [...new Set(merchants.map((m) => m.city).filter((c): c is string => Boolean(c)))].sort(), [merchants]);

  const filtered = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    return merchants.filter((m) => {
      if (city !== 'ALL' && m.city !== city) return false;
      return !q || m.firstName.toLowerCase().includes(q) || m.lastName.toLowerCase().includes(q);
    });
  }, [merchants, searchTerm, city]);

  const { data: details, isLoading: isLoadingDetails } = useQuery({
    queryKey: ['merchant-details', selected?.id],
    enabled: !!selected,
    queryFn: async () => {
      const id = (selected as UserProfile).id;
      const [offers, rating] = await Promise.all([
        merchantApi.getOffersByMerchant(id).catch(() => []),
        merchantApi.getAverageRating(id).catch(() => 0),
      ]);
      // Seules les offres réellement réservables sont présentées dans le catalogue
      const bookable = offers.filter((o) => o.status === 'AVAILABLE' && o.remainingQuantity > 0 && new Date(o.expiresAt).getTime() > Date.now());
      return { offers: bookable, rating: typeof rating === 'number' ? rating : 0 };
    },
  });

  if (selected) {
    return (
      <div className="space-y-8">
        <button onClick={() => { setSelected(null); setTab('OFFERS'); }} className="inline-flex items-center gap-2 text-sm font-medium text-muted-foreground transition hover:text-foreground">
          <ArrowLeft className="size-4" />
          Tous les commerçants
        </button>

        <section className="surface flex flex-col gap-5 p-6 sm:flex-row sm:items-center">
          <span className="grid size-20 shrink-0 place-items-center rounded-3xl bg-brand-gradient font-display text-3xl font-bold text-white shadow-lg shadow-primary/25">
            {initials(selected.firstName, selected.lastName)}
          </span>
          <div className="min-w-0 flex-1 space-y-2">
            <h1 className="font-display text-3xl font-bold">
              {selected.firstName} {selected.lastName}
            </h1>
            <div className="flex flex-wrap gap-x-5 gap-y-1 text-sm text-muted-foreground">
              {(selected.address || selected.city) && (
                <span className="flex items-center gap-1.5">
                  <MapPin className="size-4" />
                  {[selected.address, selected.city].filter(Boolean).join(', ')}
                </span>
              )}
              <span className="flex items-center gap-1.5">
                <Phone className="size-4" />
                {selected.phone || 'Téléphone non renseigné'}
              </span>
            </div>
          </div>
          <div className="text-center sm:text-right">
            <p className="font-display text-4xl font-bold">{details?.rating ? details.rating.toFixed(1) : '–'}</p>
            <StarRating value={details?.rating ?? 0} size="sm" />
          </div>
        </section>

        <FilterTabs<Tab>
          value={tab}
          onChange={setTab}
          tabs={[
            { value: 'OFFERS', label: 'Offres disponibles', count: details?.offers.length },
            { value: 'REVIEWS', label: 'Avis clients' },
          ]}
        />

        {tab === 'OFFERS' &&
          (isLoadingDetails ? (
            <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
              {Array.from({ length: 3 }).map((_, i) => (
                <Skeleton key={i} className="h-72 rounded-3xl" />
              ))}
            </div>
          ) : details && details.offers.length > 0 ? (
            <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
              {details.offers.map((offer, i) => (
                <OfferCard key={offer.id} offer={{ ...offer, merchant: { id: selected.id, firstName: selected.firstName, lastName: selected.lastName, city: selected.city } }} index={i} />
              ))}
            </div>
          ) : (
            <EmptyState icon={Store} title="Aucune offre pour le moment" description="Ce commerçant n'a pas d'offre active. Revenez bientôt !" />
          ))}

        {tab === 'REVIEWS' && <ReviewSection merchantId={selected.id} canReview={false} />}
      </div>
    );
  }

  return (
    <div className="space-y-8">
      <PageHeader title="Nos commerçants partenaires" description="Découvrez les commerces près de chez vous, leurs offres et les avis de la communauté." />

      <div className="space-y-4">
        <div className="relative max-w-xl">
          <Search className="absolute left-4 top-1/2 size-5 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder="Rechercher un commerçant par nom…" value={searchTerm} onChange={(e) => setSearchTerm(e.target.value)} className="h-13 rounded-2xl border-2 bg-card pl-12 text-base shadow-sm" />
        </div>
        {cities.length > 0 && (
          <FilterTabs<string>
            value={city}
            onChange={setCity}
            tabs={[{ value: 'ALL', label: 'Toutes les villes' }, ...cities.map((c) => ({ value: c, label: c }))]}
          />
        )}
      </div>

      {isLoading ? (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }).map((_, i) => (
            <Skeleton key={i} className="h-40 rounded-3xl" />
          ))}
        </div>
      ) : filtered.length === 0 ? (
        <EmptyState icon={Store} title="Aucun commerçant trouvé" description="Essayez un autre nom ou une autre ville." />
      ) : (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
          {filtered.map((merchant, i) => (
            <button
              key={merchant.id}
              type="button"
              onClick={() => setSelected(merchant)}
              className="surface surface-lift reveal flex items-start gap-4 p-5 text-left"
              style={stagger(i)}
            >
              <span className="grid size-14 shrink-0 place-items-center rounded-2xl bg-brand-gradient font-display text-xl font-bold text-white">
                {initials(merchant.firstName, merchant.lastName)}
              </span>
              <span className="min-w-0 space-y-1">
                <span className="block truncate font-display text-lg font-semibold">
                  {merchant.firstName} {merchant.lastName}
                </span>
                <span className="flex items-center gap-1.5 text-sm text-muted-foreground">
                  <MapPin className="size-3.5 shrink-0" />
                  <span className="truncate">{merchant.city || 'Ville non renseignée'}</span>
                </span>
                {merchant.address && <span className="block truncate text-xs text-muted-foreground/80">{merchant.address}</span>}
              </span>
            </button>
          ))}
        </div>
      )}

      <p className="text-center text-sm text-muted-foreground">
        Vous cherchez un panier précis ?{' '}
        <Link to="/offers" className="font-semibold text-primary hover:underline">
          Parcourir toutes les offres
        </Link>
      </p>
    </div>
  );
}

export default MerchantsPage;
