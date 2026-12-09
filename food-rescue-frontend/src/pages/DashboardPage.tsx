import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Activity,
  ArrowRight,
  CalendarCheck,
  MapPin,
  Package,
  Power,
  PowerOff,
  ShieldCheck,
  ShoppingBag,
  Store,
  Tag,
  Truck,
} from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import AnimatedNumber from '@/components/common/AnimatedNumber';
import { offerApi } from '@/api/offerApi';
import { reservationApi } from '@/api/reservationApi';
import { reviewApi } from '@/api/reviewApi';
import { deliveryApi } from '@/api/deliveryApi';
import { userApi } from '@/api/userApi';
import { DeliveryStatus } from '@/types/delivery';
import { getErrorMessage } from '@/lib/errors';
import { formatMAD } from '@/lib/format';
import { hasRole } from '@/lib/roles';
import { cn } from '@/lib/utils';
import { useAuthStore } from '@/store/authStore';

interface DashboardData {
  primary: number; // kg sauvés (client/commerçant) ou courses effectuées (livreur)
  active: number;
  counts: { completed: number; active: number; pending: number; cancelled: number; total: number };
  money: number; // économies (client), revenus (commerçant) ou gains (livreur)
  rating: number | null;
}

const EMPTY: DashboardData = { primary: 0, active: 0, counts: { completed: 0, active: 0, pending: 0, cancelled: 0, total: 0 }, money: 0, rating: null };
const KG_PER_PORTION = 0.5; // estimation utilisée pour l'impact écologique

function Ring({ value, className }: { value: number; className?: string }) {
  const pct = Math.max(0, Math.min(100, value));
  const r = 42;
  const c = 2 * Math.PI * r;
  return (
    <svg viewBox="0 0 100 100" className={cn('size-28 -rotate-90', className)} aria-hidden>
      <circle cx="50" cy="50" r={r} fill="none" strokeWidth="9" className="stroke-white/20" />
      <circle
        cx="50"
        cy="50"
        r={r}
        fill="none"
        strokeWidth="9"
        strokeLinecap="round"
        className="stroke-lime transition-[stroke-dashoffset] duration-1000"
        strokeDasharray={c}
        strokeDashoffset={c - (c * pct) / 100}
      />
    </svg>
  );
}

export default function DashboardPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { id, role, firstName, mfaEnabled } = useAuthStore();
  const userId = id ? String(id) : null;

  const isMerchant = hasRole(role, 'MERCHANT');
  const isConsumer = hasRole(role, 'CONSUMER');
  const isDriver = hasRole(role, 'DRIVER');
  const isAdmin = hasRole(role, 'ADMIN');

  // Profil du compte : localisation (client/commerçant) et disponibilité (livreur)
  const { data: profile } = useQuery({
    queryKey: ['profile', userId],
    queryFn: () => userApi.getProfileById(userId as string),
    enabled: !!userId,
    retry: false,
  });
  const hasLocation = profile ? Boolean(profile.latitude && profile.longitude) : true;
  const isAvailable = Boolean(profile?.isAvailable);

  const { data = EMPTY, isLoading } = useQuery({
    queryKey: ['dashboard', role, userId],
    enabled: !!userId && !isAdmin,
    queryFn: async (): Promise<DashboardData> => {
      if (isMerchant) {
        const [offers, reservations, rating] = await Promise.all([
          offerApi.getOffersByMerchant(userId as string).catch(() => []),
          reservationApi.getReservationsByMerchant(userId as string).catch(() => []),
          reviewApi.getAverageRating(userId as string).catch(() => null),
        ]);
        const activeOffers = offers.filter((o) => (o.remainingQuantity ?? o.quantity ?? 1) > 0 && o.status !== 'CANCELLED' && o.status !== 'EXPIRED');
        const done = reservations.filter((r) => r.status === 'COMPLETED' || r.status === 'CONFIRMED');
        const portions = done.reduce((acc, r) => acc + (r.quantity || 1), 0);
        return {
          primary: portions * KG_PER_PORTION,
          active: activeOffers.length,
          counts: {
            completed: reservations.filter((r) => r.status === 'COMPLETED').length,
            active: reservations.filter((r) => r.status === 'CONFIRMED').length,
            pending: reservations.filter((r) => r.status === 'PENDING').length,
            cancelled: reservations.filter((r) => r.status === 'CANCELLED').length,
            total: reservations.length,
          },
          money: reservations.filter((r) => r.status === 'COMPLETED').reduce((acc, r) => acc + (r.totalPrice || 0), 0),
          rating: rating ? Number(rating) : null,
        };
      }

      if (isDriver) {
        const deliveries = await deliveryApi.getDriverDeliveries().catch(() => []);
        const completed = deliveries.filter((d) => d.status === DeliveryStatus.DELIVERED);
        const active = deliveries.filter((d) => d.status === DeliveryStatus.ASSIGNED || d.status === DeliveryStatus.PICKED_UP);
        return {
          primary: completed.length,
          active: active.length,
          counts: { completed: completed.length, active: active.length, pending: 0, cancelled: 0, total: deliveries.length },
          money: completed.reduce((acc, d) => acc + (d.deliveryFee || 0), 0),
          rating: null,
        };
      }

      // Client
      const reservations = await reservationApi.getReservationsByUser(userId as string).catch(() => []);
      const completed = reservations.filter((r) => r.status === 'COMPLETED');
      const saved = completed.reduce((acc, r) => {
        if (r.offer?.originalPrice && r.offer?.discountedPrice) {
          const diff = r.offer.originalPrice - r.offer.discountedPrice;
          return acc + (diff > 0 ? diff * (r.quantity || 1) : 0);
        }
        return acc;
      }, 0);
      return {
        primary: completed.reduce((acc, r) => acc + (r.quantity || 1), 0) * KG_PER_PORTION,
        active: reservations.filter((r) => r.status === 'PENDING' || r.status === 'CONFIRMED').length,
        counts: {
          completed: completed.length,
          active: reservations.filter((r) => r.status === 'CONFIRMED').length,
          pending: reservations.filter((r) => r.status === 'PENDING').length,
          cancelled: reservations.filter((r) => r.status === 'CANCELLED').length,
          total: reservations.length,
        },
        money: saved,
        rating: null,
      };
    },
  });

  const toggleAvailability = useMutation({
    mutationFn: () => userApi.updateProfile(userId as string, { isAvailable: !isAvailable }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['profile', userId] });
      toast.success(!isAvailable ? 'Vous êtes en ligne : de nouvelles courses peuvent vous être proposées.' : 'Vous êtes hors ligne.');
    },
    onError: (err: unknown) => toast.error(getErrorMessage(err, 'Impossible de changer votre statut. Veuillez réessayer.')),
  });

  const { counts } = data;
  const base = counts.total > 0 ? counts.total : 1;
  const pct = (n: number) => Math.round((n / base) * 100);
  const meals = Math.round(data.primary * 4);
  const goal = isDriver ? Math.min(100, (counts.completed / 20) * 100) : Math.min(100, data.primary * 10);

  const heroCopy = isMerchant
    ? 'Suivez vos surplus et vos commandes, et offrez une seconde vie à vos invendus.'
    : isDriver
    ? 'Consultez les courses disponibles, gérez vos livraisons et suivez vos gains.'
    : isAdmin
    ? "Supervisez l'activité de la plateforme."
    : 'Chaque panier sauvé est un repas qui ne finit pas à la poubelle.';

  const links = isMerchant
    ? [
        { to: '/merchant/reservations', label: 'Réservations clients', hint: 'Valider les retraits en boutique', icon: CalendarCheck },
        { to: '/my-offers', label: 'Mes offres', hint: 'Publier et gérer vos paniers', icon: Tag },
        { to: '/my-products', label: 'Mes produits', hint: 'Votre catalogue de produits', icon: Package },
      ]
    : isDriver
    ? [{ to: '/driver/deliveries', label: 'Centre de livraison', hint: 'Accepter et suivre vos courses', icon: Truck }]
    : [
        { to: '/offers', label: 'Découvrir les offres', hint: 'Les invendus du jour près de chez vous', icon: ShoppingBag },
        { to: '/merchants', label: 'Commerçants partenaires', hint: 'Catalogues, notes et avis', icon: Store },
        { to: '/reservations', label: 'Mes réservations', hint: 'Suivre vos paniers et livraisons', icon: CalendarCheck },
      ];

  return (
    <div className="space-y-8">
      {/* Bandeau d'accueil */}
      <section className="relative overflow-hidden rounded-[2rem] bg-forest p-7 text-white shadow-xl sm:p-10">
        <div className="absolute inset-0 bg-brand-gradient opacity-90" />
        <span className="absolute -right-16 -top-20 size-80 animate-glow rounded-full bg-lime/30 blur-3xl" />
        <div className="relative z-10 flex flex-col gap-8 md:flex-row md:items-end md:justify-between">
          <div className="max-w-xl space-y-3">
            <h1 className="font-display text-4xl font-bold leading-tight sm:text-5xl">Bonjour, {firstName || 'bienvenue'}</h1>
            <p className="text-base text-white/85 sm:text-lg">{heroCopy}</p>
          </div>
          <div className="flex flex-wrap gap-3">
            {links.slice(0, 2).map((l, i) => (
              <Button
                key={l.to}
                asChild
                size="lg"
                className={cn('h-12 rounded-full px-6 font-semibold', i === 0 ? 'bg-white text-forest hover:bg-white/90' : 'bg-white/15 text-white ring-1 ring-white/30 hover:bg-white/25')}
              >
                <Link to={l.to}>
                  {l.label}
                  <ArrowRight className="ml-2 size-4" />
                </Link>
              </Button>
            ))}
          </div>
        </div>
      </section>

      {(isConsumer || isMerchant) && !hasLocation && (
        <div className="surface flex flex-col items-start gap-4 border-citrus/40 bg-citrus/8 p-5 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-start gap-3">
            <span className="grid size-10 shrink-0 place-items-center rounded-full bg-citrus/20 text-citrus">
              <MapPin className="size-5" />
            </span>
            <div>
              <p className="font-semibold">Votre localisation n'est pas configurée</p>
              <p className="text-sm text-muted-foreground">
                {isMerchant ? 'Ajoutez l\'adresse de votre boutique pour que les livreurs puissent vous trouver.' : 'Ajoutez votre adresse pour pouvoir commander.'}
              </p>
            </div>
          </div>
          <Button onClick={() => navigate('/profile')} className="btn-brand rounded-full px-6">
            Configurer mon profil
          </Button>
        </div>
      )}

      {isAdmin ? (
        <section className="surface p-8 text-center">
          <Activity className="mx-auto mb-3 size-8 text-primary" />
          <h2 className="font-display text-xl font-semibold">Espace administration</h2>
          <p className="mx-auto mt-1 max-w-md text-sm text-muted-foreground">
            Les statistiques globales de la plateforme seront disponibles prochainement.
          </p>
        </section>
      ) : (
        <>
          {/* Indicateurs */}
          <section className="grid gap-5 lg:grid-cols-4">
            <div className="relative overflow-hidden rounded-3xl bg-forest p-6 text-white lg:col-span-2">
              <div className="absolute inset-0 bg-brand-gradient opacity-80" />
              <div className="relative flex items-center justify-between gap-6">
                <div className="space-y-2">
                  <p className="text-sm font-medium text-white/80">{isDriver ? 'Courses effectuées' : isMerchant ? 'Nourriture sauvée grâce à vous' : 'Votre impact'}</p>
                  {isLoading ? (
                    <Skeleton className="h-12 w-40 bg-white/20" />
                  ) : isDriver ? (
                    <AnimatedNumber value={data.primary} className="font-display text-5xl font-bold" />
                  ) : (
                    <p className="font-display text-5xl font-bold">
                      <AnimatedNumber value={data.primary} decimals={1} />
                      <span className="ml-1.5 text-2xl font-semibold text-white/80">kg</span>
                    </p>
                  )}
                  <p className="text-sm text-white/80">
                    {isDriver ? "Objectif : 20 livraisons par semaine." : `Soit environ ${meals} repas sauvés (estimation).`}
                  </p>
                </div>
                <div className="relative grid shrink-0 place-items-center">
                  <Ring value={goal} />
                  <span className="absolute font-display text-xl font-bold">{Math.round(goal)}%</span>
                </div>
              </div>
            </div>

            <div className="surface p-6">
              <p className="text-sm text-muted-foreground">{isMerchant ? 'Offres actives' : isDriver ? 'Courses en cours' : 'Réservations en cours'}</p>
              {isLoading ? <Skeleton className="mt-3 h-10 w-16" /> : <AnimatedNumber value={data.active} className="mt-2 block font-display text-5xl font-bold" />}
              <p className="mt-2 text-xs text-muted-foreground">
                {isMerchant ? 'Disponibles à la réservation' : isDriver ? 'À livrer maintenant' : counts.pending > 0 ? `${counts.pending} en attente de paiement` : 'À récupérer ou à recevoir'}
              </p>
            </div>

            {isDriver ? (
              <div className="surface flex flex-col justify-between gap-3 p-6">
                <div>
                  <p className="text-sm text-muted-foreground">Statut</p>
                  <p className="mt-1 flex items-center gap-2 font-display text-2xl font-bold">
                    <span className="relative flex size-3">
                      {isAvailable && <span className="absolute inline-flex size-full animate-ping-soft rounded-full bg-primary/60" />}
                      <span className={cn('relative inline-flex size-3 rounded-full', isAvailable ? 'bg-primary' : 'bg-muted-foreground/40')} />
                    </span>
                    {isAvailable ? 'En ligne' : 'Hors ligne'}
                  </p>
                </div>
                <Button
                  onClick={() => toggleAvailability.mutate()}
                  disabled={toggleAvailability.isPending}
                  variant={isAvailable ? 'outline' : 'default'}
                  className={cn('w-full rounded-full', !isAvailable && 'btn-brand')}
                >
                  {toggleAvailability.isPending ? <LeafSpinner className="mr-2" /> : isAvailable ? <PowerOff className="mr-2 size-4" /> : <Power className="mr-2 size-4" />}
                  {isAvailable ? 'Passer hors ligne' : 'Passer en ligne'}
                </Button>
              </div>
            ) : (
              <div className="surface p-6">
                <p className="text-sm text-muted-foreground">{isMerchant ? 'Note moyenne' : 'Économies réalisées'}</p>
                {isLoading ? (
                  <Skeleton className="mt-3 h-10 w-24" />
                ) : isMerchant ? (
                  <p className="mt-2 font-display text-5xl font-bold text-citrus">{data.rating ? data.rating.toFixed(1) : '–'}</p>
                ) : (
                  <AnimatedNumber value={data.money} decimals={2} suffix=" MAD" className="mt-2 block font-display text-3xl font-bold text-primary" />
                )}
                <p className="mt-2 text-xs text-muted-foreground">{isMerchant ? 'Basée sur les avis clients' : 'Sur vos paniers anti-gaspi'}</p>
              </div>
            )}
          </section>

          <section className="grid gap-5 lg:grid-cols-[1.4fr_1fr]">
            <div className="surface space-y-5 p-6">
              <h2 className="font-display text-lg font-semibold">{isDriver ? 'Suivi de mes livraisons' : 'Répartition des commandes'}</h2>
              <div className="flex h-3 overflow-hidden rounded-full bg-muted">
                <div style={{ width: `${pct(counts.completed)}%` }} className="bg-primary transition-[width] duration-700" />
                <div style={{ width: `${pct(counts.active)}%` }} className="bg-sky-500 transition-[width] duration-700" />
                <div style={{ width: `${pct(counts.pending)}%` }} className="bg-citrus transition-[width] duration-700" />
                <div style={{ width: `${pct(counts.cancelled)}%` }} className="bg-destructive/70 transition-[width] duration-700" />
              </div>
              <dl className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                {[
                  { label: isDriver ? 'Livrées' : 'Terminées', value: counts.completed, dot: 'bg-primary' },
                  { label: isDriver ? 'En cours' : 'Confirmées', value: counts.active, dot: 'bg-sky-500' },
                  { label: 'En attente', value: counts.pending, dot: 'bg-citrus' },
                  { label: 'Annulées', value: counts.cancelled, dot: 'bg-destructive/70' },
                ].map((item) => (
                  <div key={item.label}>
                    <dt className="flex items-center gap-2 text-xs text-muted-foreground">
                      <span className={cn('size-2 rounded-full', item.dot)} />
                      {item.label}
                    </dt>
                    <dd className="mt-1 font-display text-2xl font-bold">{item.value}</dd>
                  </div>
                ))}
              </dl>
            </div>

            <div className="surface flex flex-col justify-between gap-4 p-6">
              <div>
                <p className="text-sm text-muted-foreground">{isMerchant ? 'Revenu encaissé' : isDriver ? 'Gains totaux' : 'Total économisé'}</p>
                <p className="mt-1 font-display text-3xl font-bold">{formatMAD(data.money)}</p>
              </div>
              <div className={cn('flex items-center gap-3 rounded-2xl p-3.5 text-sm', mfaEnabled ? 'bg-primary/10 text-primary' : 'bg-citrus/12 text-[oklch(0.5_0.13_55)] dark:text-citrus')}>
                <ShieldCheck className="size-5 shrink-0" />
                <span className="flex-1">{mfaEnabled ? 'Double authentification activée' : 'Double authentification désactivée'}</span>
                {!mfaEnabled && (
                  <Link to="/security" className="font-semibold underline-offset-2 hover:underline">
                    Activer
                  </Link>
                )}
              </div>
            </div>
          </section>
        </>
      )}

      {/* Accès rapides */}
      <section className="space-y-3">
        <h2 className="font-display text-lg font-semibold">Accès rapides</h2>
        <ul className="grid gap-3 md:grid-cols-3">
          {links.map(({ to, label, hint, icon: Icon }) => (
            <li key={to}>
              <Link to={to} className="surface surface-lift group flex items-center gap-4 p-4">
                <span className="grid size-12 shrink-0 place-items-center rounded-2xl bg-accent text-primary transition-colors group-hover:bg-primary group-hover:text-primary-foreground">
                  <Icon className="size-5" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block font-semibold">{label}</span>
                  <span className="block truncate text-xs text-muted-foreground">{hint}</span>
                </span>
                <ArrowRight className="size-4 text-muted-foreground transition-transform group-hover:translate-x-1" />
              </Link>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}
