import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Clock, MapPin, UtensilsCrossed } from 'lucide-react';
import StatusBadge from '@/components/common/StatusBadge';
import { formatMAD, resolveImageUrl, timeUntil } from '@/lib/format';
import { stagger } from '@/lib/motion';
import { cn } from '@/lib/utils';
import type { OfferWithDetails } from '@/types/offer';

interface OfferCardProps {
  offer: OfferWithDetails;
  footer?: ReactNode; // zone d'actions (gestion marchand) affichée sous la carte, hors du lien
  index?: number; // rang dans la liste, pour l'apparition échelonnée
  showStatus?: boolean;
}

export default function OfferCard({ offer, footer, index = 0, showStatus = false }: OfferCardProps) {
  const discount =
    offer.originalPrice > 0
      ? Math.round(((offer.originalPrice - offer.discountedPrice) / offer.originalPrice) * 100)
      : 0;

  const time = timeUntil(offer.expiresAt);
  const image = resolveImageUrl(offer.product?.imageUrl ?? offer.imageUrl);
  const stockRatio = offer.quantity > 0 ? Math.max(0, Math.min(1, offer.remainingQuantity / offer.quantity)) : 0;
  const lowStock = offer.remainingQuantity > 0 && offer.remainingQuantity <= 3;
  const unavailable = time.expired || offer.remainingQuantity <= 0;

  return (
    <article className="surface surface-lift reveal group flex h-full flex-col overflow-hidden" style={stagger(index)}>
      <Link to={`/offers/${offer.id}`} className="flex flex-1 flex-col">
        <div className="relative aspect-[4/3] overflow-hidden bg-muted">
          {image ? (
            <img
              src={image}
              alt={offer.product?.name ?? offer.title ?? 'Offre'}
              loading="lazy"
              className={cn('size-full object-cover transition-transform duration-500 group-hover:scale-105', unavailable && 'grayscale')}
            />
          ) : (
            <div className="grid size-full place-items-center bg-gradient-to-br from-accent to-mint text-primary/60">
              <UtensilsCrossed className="size-10" />
            </div>
          )}
          <div className="absolute inset-x-0 bottom-0 h-1/3 bg-gradient-to-t from-black/35 to-transparent" />

          {discount > 0 && !unavailable && (
            <span className="absolute left-3 top-3 rounded-full bg-gradient-to-br from-citrus to-[oklch(0.62_0.2_38)] px-3 py-1 font-display text-sm font-bold text-white shadow-lg">
              -{discount}%
            </span>
          )}
          {lowStock && !unavailable && (
            <span className="absolute right-3 top-3 rounded-full bg-black/55 px-2.5 py-1 text-xs font-semibold text-white backdrop-blur">
              Plus que {offer.remainingQuantity}
            </span>
          )}
          {unavailable && (
            <span className="absolute inset-0 grid place-items-center bg-black/45 font-display text-lg font-bold text-white">
              {time.expired ? 'Expirée' : 'Épuisée'}
            </span>
          )}
        </div>

        <div className="flex flex-1 flex-col gap-3 p-4">
          <div className="space-y-1">
            <div className="flex items-center justify-between gap-2">
              <p className="truncate text-xs font-semibold text-primary">{offer.product?.category ?? 'Anti-gaspillage'}</p>
              {showStatus && <StatusBadge kind="offer" status={offer.status} />}
            </div>
            <h3 className="line-clamp-1 font-display text-lg font-semibold">
              {offer.product?.name ?? offer.title ?? 'Offre sans titre'}
            </h3>
            {offer.merchant && (
              <p className="flex items-center gap-1 text-xs text-muted-foreground">
                <MapPin className="size-3 shrink-0" />
                <span className="truncate">
                  {offer.merchant.firstName} {offer.merchant.lastName}
                  {offer.merchant.city ? `, ${offer.merchant.city}` : ''}
                </span>
              </p>
            )}
          </div>

          <div className="mt-auto space-y-2.5">
            <div className="flex items-baseline gap-2">
              <span className="font-display text-2xl font-bold text-primary">{formatMAD(offer.discountedPrice)}</span>
              {offer.originalPrice > offer.discountedPrice && (
                <span className="text-sm text-muted-foreground line-through">{formatMAD(offer.originalPrice)}</span>
              )}
            </div>

            <div className="h-1.5 overflow-hidden rounded-full bg-muted" title={`${offer.remainingQuantity} sur ${offer.quantity} restants`}>
              <div
                className={cn('h-full rounded-full transition-[width] duration-700', lowStock ? 'bg-citrus' : 'bg-primary')}
                style={{ width: `${stockRatio * 100}%` }}
              />
            </div>

            <p className={cn('flex items-center gap-1.5 text-xs', time.urgent ? 'font-semibold text-citrus' : 'text-muted-foreground')}>
              <Clock className="size-3.5" />
              {time.label}
              <span className="ml-auto text-muted-foreground">
                {offer.remainingQuantity}/{offer.quantity} restants
              </span>
            </p>
          </div>
        </div>
      </Link>
      {footer && <div className="border-t p-3">{footer}</div>}
    </article>
  );
}
