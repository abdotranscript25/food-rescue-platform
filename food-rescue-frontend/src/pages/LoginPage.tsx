import { useState } from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { toast } from 'sonner';
import { AlertTriangle, ArrowRight, Eye, EyeOff, Lock, Mail } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import AuthShell from '@/components/auth/AuthShell';
import BrandLoader from '@/components/brand/BrandLoader';

import { authApi } from '@/api/authApi';
import { useAuthStore } from '@/store/authStore';
import { extractUserIdFromJwt } from '@/lib/jwt';
import { getErrorMessage } from '@/lib/errors';
import type { Role } from '@/types/auth';

const loginSchema = z.object({
  email: z.string().email('Email invalide'),
  password: z.string().min(1, 'Mot de passe requis'),
});

type LoginForm = z.infer<typeof loginSchema>;

export default function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const setAuth = useAuthStore((s) => s.setAuth);
  const [isLoading, setIsLoading] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const successMessage = (location.state as { message?: string } | null)?.message;

  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<LoginForm>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });

  const onSubmit = async (data: LoginForm) => {
    setIsLoading(true);
    setFormError(null);
    try {
      const response = await authApi.login(data);

      if (response.mfaRequired && response.partialToken) {
        navigate('/mfa', {
          state: { partialToken: response.partialToken, email: response.email },
        });
        return;
      }

      // Extraction de l'UUID (String)
      let resolvedId: string | null = response.id ? String(response.id) : null;
      if (!resolvedId && response.token) {
        resolvedId = extractUserIdFromJwt(response.token);
      }

      if (!resolvedId) {
        setFormError("Impossible de récupérer l'identifiant utilisateur.");
        return;
      }

      setAuth({
        id: resolvedId,
        email: response.email || data.email,
        role: response.role as Role,
        firstName: response.firstName,
        lastName: response.lastName,
        mfaEnabled: false,
      });

      toast.success(`Bienvenue ${response.firstName || 'sur Food Rescue'} !`);
      navigate('/dashboard');
    } catch (error: unknown) {
      console.error('Erreur de connexion :', error);
      // 429 : trop de tentatives (le message du serveur indique la durée du blocage)
      setFormError(getErrorMessage(error, 'Identifiants incorrects. Veuillez réessayer.'));
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <AuthShell>
      {isLoading && <BrandLoader fullscreen label="Connexion en cours…" />}

      <div className="space-y-2">
        <h1 className="font-display text-4xl font-bold">Bon retour parmi nous</h1>
        <p className="text-muted-foreground">Connectez-vous pour retrouver vos paniers et vos commandes.</p>
      </div>

      {successMessage && (
        <div className="mt-6 rounded-xl border border-primary/30 bg-primary/10 p-3 text-sm text-primary">{successMessage}</div>
      )}

      {formError && (
        <div role="alert" className="mt-6 flex items-start gap-2.5 rounded-xl border border-destructive/30 bg-destructive/10 p-3 text-sm text-destructive">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" />
          <span>{formError}</span>
        </div>
      )}

      <form onSubmit={handleSubmit(onSubmit)} className="mt-8 space-y-5" noValidate>
        <div className="space-y-2">
          <Label htmlFor="email">Adresse e-mail</Label>
          <div className="relative">
            <Mail className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              id="email"
              type="email"
              autoComplete="email"
              placeholder="vous@exemple.com"
              className="h-12 rounded-xl bg-card pl-11"
              {...register('email')}
            />
          </div>
          {errors.email && <p className="text-sm text-destructive">{errors.email.message}</p>}
        </div>

        <div className="space-y-2">
          <Label htmlFor="password">Mot de passe</Label>
          <div className="relative">
            <Lock className="absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              id="password"
              type={showPassword ? 'text' : 'password'}
              autoComplete="current-password"
              placeholder="••••••••"
              className="h-12 rounded-xl bg-card pl-11 pr-12"
              {...register('password')}
            />
            <button
              type="button"
              onClick={() => setShowPassword((v) => !v)}
              className="absolute right-3 top-1/2 -translate-y-1/2 rounded-md p-1.5 text-muted-foreground transition hover:text-foreground"
              aria-label={showPassword ? 'Masquer le mot de passe' : 'Afficher le mot de passe'}
            >
              {showPassword ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
            </button>
          </div>
          {errors.password && <p className="text-sm text-destructive">{errors.password.message}</p>}
        </div>

        <Button type="submit" disabled={isLoading} className="btn-brand h-12 w-full rounded-xl text-base font-semibold">
          Se connecter
          <ArrowRight className="ml-2 size-4" />
        </Button>
      </form>

      <p className="mt-8 text-center text-sm text-muted-foreground">
        Pas encore de compte ?{' '}
        <Link to="/register" className="font-semibold text-primary hover:underline">
          Créer un compte
        </Link>
      </p>
    </AuthShell>
  );
}
