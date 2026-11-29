import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { toast } from 'sonner';
import { AlertTriangle, ArrowRight, Lock, Mail, MapPin, Phone, ShoppingBag, Store, Truck, User } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import AuthShell from '@/components/auth/AuthShell';
import BrandLoader from '@/components/brand/BrandLoader';
import PasswordStrength from '@/components/common/PasswordStrength';

import { authApi } from '@/api/authApi';
import { useAuthStore } from '@/store/authStore';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import type { Role } from '@/types/auth';

const registerSchema = z
  .object({
    firstName: z.string().min(2, 'Prénom requis'),
    lastName: z.string().min(2, 'Nom requis'),
    email: z.string().email('Email invalide'),
    password: z.string().min(6, 'Minimum 6 caractères'),
    confirmPassword: z.string(),
    phone: z.string().optional(),
    role: z.enum(['CONSUMER', 'MERCHANT', 'DRIVER']), // ⬅️ AJOUT DRIVER
    address: z.string().optional(),
    city: z.string().optional(),
    vehicleType: z.string().optional(), // ⬅️ AJOUT
  })
  .refine((data) => data.password === data.confirmPassword, {
    message: 'Les mots de passe ne correspondent pas',
    path: ['confirmPassword'],
  });

type RegisterForm = z.infer<typeof registerSchema>;

const ROLES = [
  { value: 'CONSUMER', label: 'Client', hint: 'Je réserve des paniers', icon: ShoppingBag },
  { value: 'MERCHANT', label: 'Commerçant', hint: 'Je propose mes surplus', icon: Store },
  { value: 'DRIVER', label: 'Livreur', hint: 'Je livre des commandes', icon: Truck },
] as const;

const VEHICLES = [
  { value: 'MOTO', label: 'Moto / Scooter' },
  { value: 'VELO', label: 'Vélo' },
  { value: 'VOITURE', label: 'Voiture' },
];

export default function RegisterPage() {
  const navigate = useNavigate();
  const setAuth = useAuthStore((s) => s.setAuth);
  const [isLoading, setIsLoading] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    watch,
    setValue,
    formState: { errors },
  } = useForm<RegisterForm>({
    resolver: zodResolver(registerSchema),
    defaultValues: {
      firstName: '',
      lastName: '',
      email: '',
      password: '',
      confirmPassword: '',
      phone: '',
      role: 'CONSUMER',
      address: '',
      city: '',
      vehicleType: 'MOTO', // Valeur par défaut
    },
  });

  const selectedRole = watch('role');
  const selectedVehicle = watch('vehicleType');
  const password = watch('password');

  const onSubmit = async (data: RegisterForm) => {
    setIsLoading(true);
    setFormError(null);
    try {
      const { confirmPassword: _confirm, ...payload } = data;
      void _confirm;
      const response = await authApi.register({ ...payload, role: data.role as Role });

      // Le serveur connecte l'utilisateur dès l'inscription (cookie de session)
      const userId = response.id;
      if (!userId) {
        navigate('/login', { state: { message: 'Compte créé. Vous pouvez maintenant vous connecter.' } });
        return;
      }

      setAuth({
        id: String(userId),
        email: response.email,
        role: response.role,
        firstName: response.firstName,
        lastName: response.lastName,
      });
      toast.success(`Compte créé ! Bienvenue ${response.firstName}`);
      navigate('/dashboard');
    } catch (error: unknown) {
      setFormError(getErrorMessage(error, 'Erreur lors de la création du compte.'));
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <AuthShell wide>
      {isLoading && <BrandLoader fullscreen label="Création de votre compte…" />}

      <div className="space-y-2">
        <h1 className="font-display text-4xl font-bold">Créez votre compte</h1>
        <p className="text-muted-foreground">Deux minutes suffisent pour rejoindre la communauté Food Rescue.</p>
      </div>

      {formError && (
        <div role="alert" className="mt-6 flex items-start gap-2.5 rounded-xl border border-destructive/30 bg-destructive/10 p-3 text-sm text-destructive">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" />
          <span>{formError}</span>
        </div>
      )}

      <form onSubmit={handleSubmit(onSubmit)} className="mt-8 space-y-6" noValidate>
        <fieldset className="space-y-3">
          <legend className="mb-1 text-sm font-medium">Je suis</legend>
          <div className="grid grid-cols-3 gap-2.5">
            {ROLES.map(({ value, label, hint, icon: Icon }) => {
              const active = selectedRole === value;
              return (
                <button
                  key={value}
                  type="button"
                  onClick={() => setValue('role', value)}
                  aria-pressed={active}
                  className={cn(
                    'flex flex-col items-start gap-2 rounded-2xl border-2 p-3.5 text-left transition-all',
                    active ? 'border-primary bg-primary/8 shadow-md shadow-primary/10' : 'border-border bg-card hover:border-primary/40'
                  )}
                >
                  <Icon className={cn('size-5', active ? 'text-primary' : 'text-muted-foreground')} />
                  <span>
                    <span className="block text-sm font-semibold">{label}</span>
                    <span className="hidden text-xs text-muted-foreground sm:block">{hint}</span>
                  </span>
                </button>
              );
            })}
          </div>
        </fieldset>

        {selectedRole === 'DRIVER' && (
          <fieldset className="space-y-3 animate-in fade-in slide-in-from-top-1 duration-300">
            <legend className="mb-1 text-sm font-medium">Type de véhicule</legend>
            <div className="flex flex-wrap gap-2">
              {VEHICLES.map((v) => (
                <button
                  key={v.value}
                  type="button"
                  onClick={() => setValue('vehicleType', v.value)}
                  aria-pressed={selectedVehicle === v.value}
                  className={cn(
                    'rounded-full border px-4 py-2 text-sm font-medium transition',
                    selectedVehicle === v.value ? 'border-primary bg-primary text-primary-foreground' : 'bg-card hover:border-primary/40'
                  )}
                >
                  {v.label}
                </button>
              ))}
            </div>
          </fieldset>
        )}

        <div className="grid gap-5 sm:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor="firstName">Prénom</Label>
            <div className="relative">
              <User className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="firstName" placeholder="Ahmed" className="h-12 rounded-xl bg-card pl-11" {...register('firstName')} />
            </div>
            {errors.firstName && <p className="text-xs text-destructive">{errors.firstName.message}</p>}
          </div>
          <div className="space-y-2">
            <Label htmlFor="lastName">Nom</Label>
            <div className="relative">
              <User className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="lastName" placeholder="Benali" className="h-12 rounded-xl bg-card pl-11" {...register('lastName')} />
            </div>
            {errors.lastName && <p className="text-xs text-destructive">{errors.lastName.message}</p>}
          </div>
        </div>

        <div className="grid gap-5 sm:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor="email">Adresse e-mail</Label>
            <div className="relative">
              <Mail className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="email" type="email" autoComplete="email" placeholder="vous@exemple.com" className="h-12 rounded-xl bg-card pl-11" {...register('email')} />
            </div>
            {errors.email && <p className="text-xs text-destructive">{errors.email.message}</p>}
          </div>
          <div className="space-y-2">
            <Label htmlFor="phone">Téléphone (optionnel)</Label>
            <div className="relative">
              <Phone className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="phone" placeholder="+212 6XX XXX XXX" className="h-12 rounded-xl bg-card pl-11" {...register('phone')} />
            </div>
          </div>
        </div>

        <div className="grid gap-5 sm:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor="password">Mot de passe</Label>
            <div className="relative">
              <Lock className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="password" type="password" autoComplete="new-password" placeholder="••••••" className="h-12 rounded-xl bg-card pl-11" {...register('password')} />
            </div>
            {errors.password && <p className="text-xs text-destructive">{errors.password.message}</p>}
          </div>
          <div className="space-y-2">
            <Label htmlFor="confirmPassword">Confirmer</Label>
            <div className="relative">
              <Lock className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="confirmPassword" type="password" autoComplete="new-password" placeholder="••••••" className="h-12 rounded-xl bg-card pl-11" {...register('confirmPassword')} />
            </div>
            {errors.confirmPassword && <p className="text-xs text-destructive">{errors.confirmPassword.message}</p>}
          </div>
        </div>
        <PasswordStrength password={password} />

        <div className="grid gap-5 sm:grid-cols-2">
          <div className="space-y-2">
            <Label htmlFor="address">Adresse (optionnel)</Label>
            <div className="relative">
              <MapPin className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input id="address" placeholder="Rue…" className="h-12 rounded-xl bg-card pl-11" {...register('address')} />
            </div>
          </div>
          <div className="space-y-2">
            <Label htmlFor="city">Ville (optionnel)</Label>
            <Input id="city" placeholder="Casablanca" className="h-12 rounded-xl bg-card" {...register('city')} />
          </div>
        </div>

        <Button type="submit" disabled={isLoading} className="btn-brand h-12 w-full rounded-xl text-base font-semibold">
          Créer mon compte
          <ArrowRight className="ml-2 size-4" />
        </Button>
      </form>

      <p className="mt-8 text-center text-sm text-muted-foreground">
        Déjà un compte ?{' '}
        <Link to="/login" className="font-semibold text-primary hover:underline">
          Se connecter
        </Link>
      </p>
    </AuthShell>
  );
}