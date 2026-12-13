import { useNavigate } from 'react-router-dom';
import { Clock, XCircle } from 'lucide-react';
import { Button } from '@/components/ui/button';

export default function PaymentCancelPage() {
  const navigate = useNavigate();

  return (
    <div className="mx-auto mt-6 max-w-lg text-center sm:mt-14">
      <div className="surface px-6 py-12 sm:px-10">
        <span className="mx-auto grid size-24 animate-pop place-items-center rounded-full bg-destructive/10 text-destructive">
          <XCircle className="size-12" />
        </span>

        <h1 className="mt-8 font-display text-3xl font-bold">Paiement annulé</h1>
        <p className="mx-auto mt-3 max-w-sm text-muted-foreground">
          Vous avez quitté le paiement : aucun montant n'a été débité.
        </p>

        <div className="mx-auto mt-6 flex max-w-sm items-start gap-3 rounded-2xl bg-muted p-4 text-left text-sm text-muted-foreground">
          <Clock className="mt-0.5 size-4 shrink-0 text-primary" />
          <p>Le panier que vous aviez choisi est libéré automatiquement au bout d'environ 35 minutes. Vous pouvez aussi recommencer tout de suite.</p>
        </div>

        <div className="mt-8 flex flex-col gap-3 sm:flex-row sm:justify-center">
          <Button onClick={() => navigate('/offers')} className="btn-brand h-12 rounded-full px-7 font-semibold">
            Retour aux offres
          </Button>
          <Button variant="outline" onClick={() => navigate('/reservations')} className="h-12 rounded-full px-7">
            Mes réservations
          </Button>
        </div>
      </div>
    </div>
  );
}
