import { useEffect, useMemo } from 'react';
import type { CSSProperties } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import { ArrowRight } from 'lucide-react';
import { Button } from '@/components/ui/button';

const COLORS = ['var(--leaf)', 'var(--lime)', 'var(--citrus)', 'var(--forest)'];

export default function PaymentSuccessPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams] = useSearchParams();
  const sessionId = searchParams.get('session_id');

  // Le webhook Stripe confirme la réservation côté serveur : on rafraîchit simplement les listes
  useEffect(() => {
    void queryClient.invalidateQueries({ queryKey: ['my-reservations'] });
    void queryClient.invalidateQueries({ queryKey: ['available-offers'] });
    void queryClient.invalidateQueries({ queryKey: ['offers'] });
  }, [queryClient, sessionId]);

  // Confettis : positions calculées une fois, de façon déterministe
  const pieces = useMemo(
    () =>
      Array.from({ length: 22 }, (_, i) => {
        const angle = (i / 22) * Math.PI * 2;
        const distance = 90 + ((i * 37) % 70);
        return {
          x: Math.cos(angle) * distance,
          y: Math.sin(angle) * distance - 20,
          r: (i * 83) % 360,
          color: COLORS[i % COLORS.length],
          delay: (i % 5) * 40,
        };
      }),
    []
  );

  return (
    <div className="mx-auto mt-6 max-w-lg text-center sm:mt-14">
      <div className="surface px-6 py-12 sm:px-10">
        <div className="relative mx-auto grid size-28 place-items-center">
          {pieces.map((p, i) => (
            <span
              key={i}
              className="absolute left-1/2 top-1/2 size-2 rounded-[2px]"
              style={
                {
                  background: p.color,
                  '--x': `${p.x}px`,
                  '--y': `${p.y}px`,
                  '--r': `${p.r}deg`,
                  animation: `confetti 1.1s ${0.35 + p.delay / 1000}s ease-out both`,
                } as CSSProperties
              }
            />
          ))}
          <span className="absolute inset-0 animate-ping-soft rounded-full bg-primary/20" />
          <span className="relative grid size-24 animate-pop place-items-center rounded-full bg-brand-gradient text-white shadow-xl shadow-primary/30">
            <svg viewBox="0 0 24 24" className="size-12" fill="none" stroke="currentColor" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
              <path
                pathLength={1}
                d="M5 12.5l4.5 4.5L19 7.5"
                style={{ strokeDasharray: 1, strokeDashoffset: 1, animation: 'draw 0.6s 0.45s ease-out forwards' }}
              />
            </svg>
          </span>
        </div>

        <h1 className="mt-8 font-display text-3xl font-bold sm:text-4xl">Paiement réussi, merci !</h1>
        <p className="mx-auto mt-3 max-w-sm text-muted-foreground">
          Votre panier est réservé. Un e-mail de confirmation vous a été envoyé. Retrouvez le détail, et le suivi si vous avez choisi la livraison, dans vos réservations.
        </p>

        <div className="mt-8 flex flex-col gap-3 sm:flex-row sm:justify-center">
          <Button onClick={() => navigate('/reservations')} className="btn-brand h-12 rounded-full px-7 font-semibold">
            Voir mes réservations
            <ArrowRight className="ml-2 size-4" />
          </Button>
          <Button variant="outline" onClick={() => navigate('/offers')} className="h-12 rounded-full px-7">
            Découvrir d'autres offres
          </Button>
        </div>
      </div>
    </div>
  );
}
