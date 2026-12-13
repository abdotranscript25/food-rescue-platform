import { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, ArrowLeft, Clock, CreditCard, MapPin, Minus, Package, Plus, ShieldCheck, Store, Truck, UtensilsCrossed } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { ReviewSection } from '@/components/ui/ReviewSection';
import BrandLoader from '@/components/brand/BrandLoader';
import AnimatedNumber from '@/components/common/AnimatedNumber';
import EmptyState from '@/components/common/EmptyState';
import { offerApi } from '@/api/offerApi';
import { reservationApi } from '@/api/reservationApi';
import { paymentApi } from '@/api/paymentApi';
import { userApi } from '@/api/userApi';
import axiosClient from '@/api/axiosClient';
import { getErrorMessage } from '@/lib/errors';
import { formatMAD, initials, resolveImageUrl, timeUntil } from '@/lib/format';
import { hasRole } from '@/lib/roles';
import { cn } from '@/lib/utils';
import { useAuthStore } from '@/store/authStore';

export default function OfferDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { isAuthenticated, role, id: userId } = useAuthStore();
  const queryClient = useQueryClient();

  const [quantity, setQuantity] = useState(1);
  const [deliveryType, setDeliveryType] = useState<'PICKUP' | 'DELIVERY'>('PICKUP');
  const [isProcessingPayment, setIsProcessingPayment] = useState(false);

  // Rafraîchit le compte à rebours toutes les 30 secondes
  const [, setTick] = useState(0);
  useEffect(() => {
    const timer = setInterval(() => setTick((v) => v + 1), 30_000);
    return () => clearInterval(timer);
  }, []);

  const { data: offer, isLoading, isError } = useQuery({
    queryKey: ['offer', id],
    queryFn: () => offerApi.getOfferById(Number(id)),
    enabled: !!id,
  });

  const merchantId = offer?.merchant?.id ?? offer?.merchantId;

  // Vue publique du commerçant (nom, ville, adresse de la boutique)
  const { data: merchant } = useQuery({
    queryKey: ['merchant', merchantId],
    queryFn: () => userApi.getProfileById(String(merchantId)),
    enabled: !!merchantId,
    retry: false,
  });

  // Frais de livraison estimés selon la distance (le montant final est calculé et confirmé par le serveur)
  const feeQuery = useQuery({
    queryKey: ['delivery-fee', id, userId],
    queryFn: () => reservationApi.estimateDeliveryFee(Number(id), String(userId)),
    enabled: deliveryType === 'DELIVERY' && !!id && !!userId,
    retry: false,
    staleTime: 60_000,
  });
  const deliveryFee = feeQuery.data ?? 15;

  const reservationMutation = useMutation({
    mutationFn: async () => {
      if (!isAuthenticated) {
        throw new Error('Veuillez vous connecter en tant que consommateur pour réserver.');
      }
      if (!offer) {
        throw new Error("L'offre n'est pas chargée.");
      }

      // Vérification de la localisation du client (lue à jour depuis le profil, pas depuis le store)
      let profile: { latitude?: number | null; longitude?: number | null } | null = null;
      try {
        const res = await axiosClient.get(`/api/users/profiles/${userId}`);
        profile = res.data;
      } catch (err) {
        console.error('Erreur lors de la lecture du profil client:', err);
      }

      if (profile?.latitude == null || profile?.longitude == null) {
        throw new Error("Veuillez configurer votre adresse de livraison dans votre profil avant de commander (menu « Mon profil »).");
      }

      setIsProcessingPayment(true);

      // 1. Création de la réservation dans le backend
      const reservation = await reservationApi.createReservation({
        offerId: Number(id),
        quantity,
        deliveryType,
      });

      // 2. Traitement du paiement dans le payment-service (le montant officiel est recalculé côté serveur)
      try {
        const baseAmount = offer.discountedPrice * quantity;
        const currentDeliveryFee = deliveryType === 'DELIVERY' ? deliveryFee : 0;

        const paymentResponse = await paymentApi.processPayment({
          reservationId: reservation.id,
          clientId: userId ? String(userId) : 'unknown',
          amount: baseAmount + currentDeliveryFee,
          paymentMethod: 'STRIPE',
        });

        // 3. REDIRECTION DIRECTE VERS STRIPE
        const checkoutUrl = (paymentResponse as { checkoutUrl?: string }).checkoutUrl;
        if (checkoutUrl) {
          window.location.href = checkoutUrl;
        } else {
          throw new Error("L'URL de paiement Stripe n'a pas été retournée par le serveur.");
        }
      } catch (payErr: unknown) {
        setIsProcessingPayment(false);
        throw new Error(getErrorMessage(payErr, 'Erreur de paiement'), { cause: payErr });
      }

      return reservation;
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['my-reservations'] });
      void queryClient.invalidateQueries({ queryKey: ['offers'] });
      // L'utilisateur est redirigé vers Stripe : rien d'autre à faire ici.
    },
    onError: (err: unknown) => {
      setIsProcessingPayment(false);
      toast.error(getErrorMessage(err, 'Erreur lors de la réservation.'));
    },
  });

  if (isLoading) {
    return (
      <div className="mx-auto grid max-w-6xl gap-8 lg:grid-cols-[1.15fr_0.85fr]">
        <Skeleton className="aspect-[4/3] w-full rounded-3xl" />
        <div className="space-y-4">
          <Skeleton className="h-8 w-2/3" />
          <Skeleton className="h-4 w-full" />
          <Skeleton className="h-44 w-full rounded-3xl" />
        </div>
      </div>
    );
  }

  if (isError || !offer) {
    return (
      <EmptyState
        icon={Package}
        title="Offre introuvable"
        description="Cette offre n'existe plus ou le lien est invalide."
        action={
          <Button onClick={() => navigate('/offers')} className="btn-brand rounded-full px-6">
            Voir les offres
          </Button>
        }
      />
    );
  }

  const time = timeUntil(offer.expiresAt);
  const maxStock = offer.remainingQuantity ?? 0;
  const cantReserve = time.expired || maxStock <= 0 || offer.status === 'CANCELLED';
  const safeQuantity = Math.min(quantity, Math.max(1, maxStock));
  const discount =
    offer.originalPrice > 0 ? Math.round(((offer.originalPrice - offer.discountedPrice) / offer.originalPrice) * 100) : 0;
  const total = offer.discountedPrice * safeQuantity + (deliveryType === 'DELIVERY' ? deliveryFee : 0);
  const image = resolveImageUrl(offer.product?.imageUrl ?? offer.imageUrl);
  const isConsumer = hasRole(role, 'CONSUMER');

  return (
    <div className="mx-auto max-w-6xl space-y-10">
      {(reservationMutation.isPending || isProcessingPayment) && (
        <BrandLoader fullscreen label="Préparation du paiement sécurisé…" />
      )}

      <button
        onClick={() => navigate(-1)}
        className="inline-flex items-center gap-2 text-sm font-medium text-muted-foreground transition hover:text-foreground"
      >
        <ArrowLeft className="size-4" />
        Retour
      </button>

      <div className="grid gap-8 lg:grid-cols-[1.15fr_0.85fr] lg:items-start">
        <div className="space-y-6">
          <div className="surface relative aspect-[4/3] overflow-hidden">
            {image ? (
              <img src={image} alt={offer.product?.name ?? offer.title ?? 'Offre'} className={cn('size-full object-cover', cantReserve && 'grayscale')} />
            ) : (
              <div className="grid size-full place-items-center bg-gradient-to-br from-accent to-mint text-primary/60">
                <UtensilsCrossed className="size-16" />
              </div>
            )}
            {discount > 0 && !cantReserve && (
              <span className="absolute left-4 top-4 rounded-full bg-gradient-to-br from-citrus to-[oklch(0.62_0.2_38)] px-4 py-1.5 font-display text-lg font-bold text-white shadow-lg">
                -{discount}%
              </span>
            )}
            {cantReserve && (
              <span className="absolute inset-0 grid place-items-center bg-black/50 font-display text-2xl font-bold text-white">
                {time.expired ? 'Offre expirée' : 'Épuisée'}
              </span>
            )}
          </div>

          <div className="space-y-3">
            <p className="text-sm font-semibold text-primary">{offer.product?.category ?? 'Anti-gaspillage'}</p>
            <h1 className="font-display text-3xl font-bold sm:text-4xl">{offer.product?.name ?? offer.title ?? 'Offre spéciale'}</h1>
            <p className="leading-relaxed text-muted-foreground">
              {offer.product?.description || offer.description || 'Profitez de cette offre anti-gaspillage de qualité.'}
            </p>
          </div>

          {merchant && (
            <div className="surface flex items-center gap-4 p-4">
              <span className="grid size-12 shrink-0 place-items-center rounded-full bg-brand-gradient font-display text-lg font-bold text-white">
                {initials(merchant.firstName, merchant.lastName)}
              </span>
              <div className="min-w-0">
                <p className="text-xs text-muted-foreground">Proposé par</p>
                <p className="truncate font-semibold">
                  {merchant.firstName} {merchant.lastName}
                </p>
                {(merchant.address || merchant.city) && (
                  <p className="flex items-center gap-1 truncate text-xs text-muted-foreground">
                    <MapPin className="size-3 shrink-0" />
                    {[merchant.address, merchant.city].filter(Boolean).join(', ')}
                  </p>
                )}
              </div>
              <Store className="ml-auto size-5 shrink-0 text-primary/50" />
            </div>
          )}
        </div>

        <aside className="surface space-y-6 p-6 lg:sticky lg:top-24">
          <div className="space-y-1">
            <div className="flex items-baseline gap-3">
              <AnimatedNumber value={total} decimals={2} suffix=" MAD" className="font-display text-4xl font-bold text-primary" duration={500} />
              {safeQuantity === 1 && deliveryType === 'PICKUP' && offer.originalPrice > offer.discountedPrice && (
                <span className="text-lg text-muted-foreground line-through">{formatMAD(offer.originalPrice)}</span>
              )}
            </div>
            <p className="text-xs text-muted-foreground">
              {formatMAD(offer.discountedPrice)} / unité
              {deliveryType === 'DELIVERY' && `, plus ${formatMAD(deliveryFee)} de livraison`}
            </p>
          </div>

          <ul className="space-y-2.5 text-sm">
            <li className={cn('flex items-center gap-2.5', time.urgent ? 'font-semibold text-citrus' : 'text-muted-foreground')}>
              <Clock className="size-4 shrink-0" />
              {time.label}
            </li>
            <li className="flex items-center gap-2.5 text-muted-foreground">
              <Package className="size-4 shrink-0" />
              {maxStock} unité{maxStock > 1 ? 's' : ''} restante{maxStock > 1 ? 's' : ''}
            </li>
          </ul>

          {isConsumer ? (
            !cantReserve ? (
              <div className="space-y-5 border-t pt-5">
                <div className="flex items-center justify-between">
                  <span className="text-sm font-medium">Quantité</span>
                  <div className="flex items-center gap-1 rounded-full border bg-background p-1">
                    <Button
                      variant="ghost"
                      size="icon"
                      className="size-9 rounded-full"
                      onClick={() => setQuantity(Math.max(1, safeQuantity - 1))}
                      disabled={safeQuantity <= 1 || isProcessingPayment}
                      aria-label="Diminuer la quantité"
                    >
                      <Minus className="size-4" />
                    </Button>
                    <span className="w-8 text-center font-display text-lg font-bold">{safeQuantity}</span>
                    <Button
                      variant="ghost"
                      size="icon"
                      className="size-9 rounded-full"
                      onClick={() => setQuantity(Math.min(maxStock, safeQuantity + 1))}
                      disabled={safeQuantity >= maxStock || isProcessingPayment}
                      aria-label="Augmenter la quantité"
                    >
                      <Plus className="size-4" />
                    </Button>
                  </div>
                </div>

                <fieldset className="space-y-2.5">
                  <legend className="mb-1 text-sm font-medium">Mode de récupération</legend>
                  {(
                    [
                      { value: 'PICKUP', title: 'Retrait en magasin', sub: 'Gratuit', icon: Store },
                      { value: 'DELIVERY', title: 'Livraison à domicile', sub: `+ ${formatMAD(deliveryFee)}${feeQuery.isError ? ' (estimation)' : ''}`, icon: Truck },
                    ] as const
                  ).map(({ value, title, sub, icon: Icon }) => (
                    <label
                      key={value}
                      className={cn(
                        'flex cursor-pointer items-center gap-3 rounded-2xl border-2 p-3.5 transition-all',
                        deliveryType === value ? 'border-primary bg-primary/8 shadow-md shadow-primary/10' : 'hover:border-primary/40'
                      )}
                    >
                      <input
                        type="radio"
                        name="deliveryType"
                        value={value}
                        checked={deliveryType === value}
                        onChange={() => setDeliveryType(value)}
                        className="sr-only"
                      />
                      <span className={cn('grid size-10 shrink-0 place-items-center rounded-xl', deliveryType === value ? 'bg-primary text-primary-foreground' : 'bg-muted text-muted-foreground')}>
                        <Icon className="size-5" />
                      </span>
                      <span className="flex-1">
                        <span className="block text-sm font-semibold">{title}</span>
                        <span className={cn('text-xs', value === 'DELIVERY' ? 'font-medium text-primary' : 'text-muted-foreground')}>{sub}</span>
                      </span>
                    </label>
                  ))}
                </fieldset>

                <Button
                  className="btn-brand h-14 w-full rounded-2xl text-base font-semibold"
                  onClick={() => reservationMutation.mutate()}
                  disabled={reservationMutation.isPending || isProcessingPayment}
                >
                  <CreditCard className="mr-2 size-5" />
                  Payer {formatMAD(total)}
                </Button>

                <p className="flex items-center justify-center gap-1.5 text-xs text-muted-foreground">
                  <ShieldCheck className="size-3.5 text-primary" />
                  Paiement sécurisé par Stripe. Le montant final est confirmé par le serveur.
                </p>
              </div>
            ) : (
              <div className="flex items-center justify-center gap-2 rounded-2xl bg-destructive/10 p-4 text-center text-sm font-medium text-destructive">
                <AlertTriangle className="size-4 shrink-0" />
                {time.expired ? "Cette offre n'est plus valide." : 'Toutes les portions ont été sauvées !'}
              </div>
            )
          ) : (
            <p className="rounded-2xl bg-muted p-4 text-sm text-muted-foreground">
              La réservation est réservée aux comptes clients. Connectez-vous avec un compte client pour commander ce panier.
            </p>
          )}
        </aside>
      </div>

      {merchantId && (
        <section className="space-y-4">
          <h2 className="font-display text-2xl font-bold">Avis sur le commerçant</h2>
          <ReviewSection merchantId={merchantId} canReview={false} />
        </section>
      )}
    </div>
  );
}
