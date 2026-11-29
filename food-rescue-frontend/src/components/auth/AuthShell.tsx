import type { ReactNode } from 'react';
import { ShieldCheck, ShoppingBag, Truck } from 'lucide-react';
import Logo from '@/components/brand/Logo';

const PERKS = [
  { icon: ShoppingBag, title: 'Des paniers à prix réduit', text: 'Les invendus des commerçants près de chez vous, réservés en quelques clics.' },
  { icon: ShieldCheck, title: 'Paiement sécurisé', text: 'Réglez en ligne avec Stripe, votre carte n\'est jamais stockée chez nous.' },
  { icon: Truck, title: 'Retrait ou livraison', text: 'Passez en magasin ou faites-vous livrer à domicile.' },
];

// Mise en page commune des écrans de connexion, d'inscription et de vérification
export default function AuthShell({ children, wide = false }: { children: ReactNode; wide?: boolean }) {
  return (
    <div className="grid min-h-screen lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <aside className="relative hidden overflow-hidden bg-forest text-white lg:flex">
        <div className="absolute inset-0 bg-brand-gradient opacity-90" />
        <span className="absolute -left-24 -top-24 size-[26rem] animate-glow rounded-full bg-lime/25 blur-3xl" />
        <span className="absolute -bottom-32 -right-24 size-[30rem] animate-glow rounded-full bg-emerald-300/25 blur-3xl [animation-delay:1.2s]" />
        <div className="relative z-10 flex w-full flex-col justify-between p-12 xl:p-16">
          <Logo light size={40} />

          <div className="max-w-md space-y-10">
            <div className="space-y-4">
              <h2 className="font-display text-5xl font-bold leading-[1.05] xl:text-6xl">Sauvez des repas, pas des poubelles.</h2>
              <p className="text-lg text-white/80">
                Food Rescue relie les commerçants qui ont des surplus aux personnes qui en profitent, au bon prix.
              </p>
            </div>

            <ul className="space-y-5">
              {PERKS.map(({ icon: Icon, title, text }) => (
                <li key={title} className="flex gap-4">
                  <span className="grid size-11 shrink-0 place-items-center rounded-2xl bg-white/15 ring-1 ring-white/25 backdrop-blur">
                    <Icon className="size-5" />
                  </span>
                  <div>
                    <p className="font-semibold">{title}</p>
                    <p className="text-sm text-white/75">{text}</p>
                  </div>
                </li>
              ))}
            </ul>
          </div>

          <p className="text-sm text-white/65">© 2026 Food Rescue Platform</p>
        </div>
      </aside>

      <main className="app-bg flex items-center justify-center px-5 py-10 sm:px-10">
        <div className={wide ? 'w-full max-w-xl' : 'w-full max-w-md'}>
          <Logo className="mb-8 lg:hidden" />
          {children}
        </div>
      </main>
    </div>
  );
}