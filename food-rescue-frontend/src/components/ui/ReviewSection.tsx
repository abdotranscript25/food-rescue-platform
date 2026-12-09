import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { MessageSquare } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import StarRating from '@/components/common/StarRating';
import { reviewApi } from '@/api/reviewApi';
import { getErrorMessage } from '@/lib/errors';
import { formatDate, initials } from '@/lib/format';
import { checkText } from '@/lib/validation';
import { useAuthStore } from '@/store/authStore';

interface ReviewSectionProps {
  merchantId: string | number;
  clientId?: string; // ⬅️ MODIFIÉ : UUID (string). Avant : Number(clientId) donnait NaN avec un UUID
  canReview?: boolean;
}

export function ReviewSection({ merchantId, clientId, canReview = false }: ReviewSectionProps) {
  const cleanMerchantId = String(merchantId || '').trim();
  const queryClient = useQueryClient();
  const { firstName, lastName } = useAuthStore();

  const [rating, setRating] = useState(5);
  const [comment, setComment] = useState('');

  const { data, isLoading } = useQuery({
    queryKey: ['reviews', cleanMerchantId],
    queryFn: async () => {
      const [reviews, average] = await Promise.all([
        reviewApi.getReviewsByMerchant(cleanMerchantId),
        reviewApi.getAverageRating(cleanMerchantId),
      ]);
      return { reviews: Array.isArray(reviews) ? reviews : [], average: typeof average === 'number' ? average : 0 };
    },
    enabled: Boolean(cleanMerchantId),
  });

  const reviews = data?.reviews ?? [];
  const average = data?.average ?? 0;

  const submit = useMutation({
    mutationFn: () =>
      reviewApi.createReview({
        merchantId: cleanMerchantId,
        clientId: clientId ?? '',
        rating,
        comment: comment.trim(),
        clientName: `${firstName ?? ''} ${lastName ?? ''}`.trim() || 'Client',
      }),
    onSuccess: async () => {
      toast.success('Merci ! Votre avis a été publié.');
      setComment('');
      await queryClient.invalidateQueries({ queryKey: ['reviews', cleanMerchantId] });
    },
    onError: (err: unknown) => toast.error(getErrorMessage(err, "Erreur lors de l'envoi de l'avis.")),
  });

  // Répartition des notes (de 5 à 1 étoile)
  const distribution = [5, 4, 3, 2, 1].map((n) => ({
    stars: n,
    count: reviews.filter((r) => Math.round(r.rating) === n).length,
  }));

  if (isLoading) {
    return <Skeleton className="h-44 w-full rounded-3xl" />;
  }

  return (
    <div className="space-y-5">
      <div className="surface grid gap-6 p-6 sm:grid-cols-[auto_1fr] sm:items-center">
        <div className="text-center sm:pr-6">
          <p className="font-display text-5xl font-bold">{average ? average.toFixed(1) : '–'}</p>
          <StarRating value={average} className="mt-1" />
          <p className="mt-1.5 text-xs text-muted-foreground">
            {reviews.length} avis client{reviews.length > 1 ? 's' : ''}
          </p>
        </div>
        <ul className="space-y-1.5">
          {distribution.map(({ stars, count }) => (
            <li key={stars} className="flex items-center gap-3 text-xs text-muted-foreground">
              <span className="w-3 text-right">{stars}</span>
              <span className="h-2 flex-1 overflow-hidden rounded-full bg-muted">
                <span
                  className="block h-full rounded-full bg-citrus transition-[width] duration-700"
                  style={{ width: reviews.length ? `${(count / reviews.length) * 100}%` : '0%' }}
                />
              </span>
              <span className="w-5">{count}</span>
            </li>
          ))}
        </ul>
      </div>

      {canReview && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const problem = checkText('Commentaire', comment, 500, false);
            if (problem) {
              toast.error(problem);
              return;
            }
            submit.mutate();
          }}
          className="surface space-y-4 p-6"
        >
          <h4 className="flex items-center gap-2 font-display text-lg font-semibold">
            <MessageSquare className="size-4 text-primary" />
            Partagez votre expérience
          </h4>
          <StarRating value={rating} onChange={setRating} size="lg" />
          <div>
            <textarea
              value={comment}
              onChange={(e) => setComment(e.target.value.slice(0, 500))}
              rows={3}
              placeholder="Qualité du panier, accueil, ponctualité…"
              className="w-full rounded-xl border bg-card px-4 py-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-primary/15"
            />
            <p className="mt-1 text-right text-xs text-muted-foreground">{comment.length}/500</p>
          </div>
          <Button type="submit" disabled={submit.isPending || !clientId} className="btn-brand h-11 rounded-full px-6 font-semibold">
            {submit.isPending && <LeafSpinner className="mr-2" />}
            Publier mon avis
          </Button>
        </form>
      )}

      {reviews.length > 0 && (
        <ul className="space-y-3">
          {reviews.map((review, i) => (
            <li key={review.id ?? i} className="surface flex gap-4 p-5">
              <span className="grid size-10 shrink-0 place-items-center rounded-full bg-accent text-sm font-bold text-primary">
                {initials(review.clientName?.split(' ')[0], review.clientName?.split(' ')[1])}
              </span>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-sm font-semibold">{review.clientName || 'Client'}</p>
                  <StarRating value={review.rating} size="sm" />
                </div>
                {review.comment && <p className="mt-1.5 text-sm leading-relaxed text-muted-foreground">{review.comment}</p>}
                {review.createdAt && <p className="mt-2 text-xs text-muted-foreground/70">{formatDate(review.createdAt)}</p>}
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
