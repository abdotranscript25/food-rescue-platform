import { Navigate } from 'react-router-dom';

// Cette ancienne page réservait un panier SANS passer par le paiement Stripe.
// Elle redirige maintenant vers le catalogue : la réservation se fait depuis la fiche d'une offre (avec paiement).
export default function ConsumerOffersPage() {
  return <Navigate to="/offers" replace />;
}
