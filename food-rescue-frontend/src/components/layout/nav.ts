import {
  CalendarCheck,
  LayoutDashboard,
  Package,
  ShieldCheck,
  ShoppingBag,
  Store,
  Tag,
  Truck,
  UserRound,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';

export interface NavItem {
  to: string;
  label: string;
  short: string; // libellé court de la barre mobile
  icon: LucideIcon;
  roles: string[];
  mobileRoles?: string[]; // rôles pour lesquels l'entrée apparaît dans la barre du bas (5 maximum par rôle)
}

const ALL = ['CONSUMER', 'MERCHANT', 'DRIVER', 'ADMIN'];

export const NAV_ITEMS: NavItem[] = [
  { to: '/dashboard', label: 'Tableau de bord', short: 'Accueil', icon: LayoutDashboard, roles: ALL, mobileRoles: ALL },
  { to: '/offers', label: 'Offres disponibles', short: 'Offres', icon: ShoppingBag, roles: ['CONSUMER', 'MERCHANT', 'ADMIN'], mobileRoles: ['CONSUMER', 'ADMIN'] },
  { to: '/merchants', label: 'Commerçants', short: 'Commerces', icon: Store, roles: ['CONSUMER', 'ADMIN'], mobileRoles: ['CONSUMER'] },
  { to: '/reservations', label: 'Mes réservations', short: 'Paniers', icon: CalendarCheck, roles: ['CONSUMER'], mobileRoles: ['CONSUMER'] },
  { to: '/driver/deliveries', label: 'Centre de livraison', short: 'Courses', icon: Truck, roles: ['DRIVER'], mobileRoles: ['DRIVER'] },
  { to: '/merchant/reservations', label: 'Réservations clients', short: 'Commandes', icon: CalendarCheck, roles: ['MERCHANT', 'ADMIN'], mobileRoles: ['MERCHANT', 'ADMIN'] },
  { to: '/my-offers', label: 'Mes offres', short: 'Mes offres', icon: Tag, roles: ['MERCHANT', 'ADMIN'], mobileRoles: ['MERCHANT', 'ADMIN'] },
  { to: '/my-products', label: 'Mes produits', short: 'Produits', icon: Package, roles: ['MERCHANT'], mobileRoles: ['MERCHANT'] },
  { to: '/security', label: 'Sécurité (MFA)', short: 'Sécurité', icon: ShieldCheck, roles: ALL },
  { to: '/profile', label: 'Mon profil', short: 'Profil', icon: UserRound, roles: ALL, mobileRoles: ALL },
];
