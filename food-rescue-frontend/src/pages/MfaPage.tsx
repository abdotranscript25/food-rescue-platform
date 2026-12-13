import { useEffect, useState } from 'react';
import { useNavigate, useLocation, Link } from 'react-router-dom';
import { toast } from 'sonner';
import { AlertTriangle, ArrowLeft, ShieldCheck } from 'lucide-react';

import { Button } from '@/components/ui/button';
import AuthShell from '@/components/auth/AuthShell';
import BrandLoader, { LeafSpinner } from '@/components/brand/BrandLoader';
import OtpInput from '@/components/common/OtpInput';

import { authApi } from '@/api/authApi';
import { useAuthStore } from '@/store/authStore';
import { extractUserIdFromJwt } from '@/lib/jwt';
import { getErrorMessage } from '@/lib/errors';
import type { Role } from '@/types/auth';

export default function MfaPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const setAuth = useAuthStore((s) => s.setAuth);

  const state = location.state as { partialToken?: string; email?: string } | null;
  const partialToken = state?.partialToken;
  const email = state?.email;

  const [code, setCode] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (!partialToken) {
      navigate('/login');
    }
  }, [partialToken, navigate]);

  const submit = async (value: string) => {
    if (value.length !== 6) {
      toast.error('Le code doit contenir 6 chiffres');
      return;
    }
    if (!partialToken || isLoading) return;

    setIsLoading(true);
    setFormError(null);
    try {
      const response = await authApi.mfaValidate({ partialToken, code: value });

      if (response.token) {
        const userEmail = response.email || email || '';
        const resolvedId = response.id || extractUserIdFromJwt(response.token) || useAuthStore.getState().id;

        if (!resolvedId) {
          setFormError("Impossible d'extraire l'identifiant du compte.");
          return;
        }

        setAuth({
          id: String(resolvedId),
          email: userEmail,
          role: response.role as Role,
          firstName: response.firstName,
          lastName: response.lastName,
          mfaEnabled: true,
        });

        toast.success('Connexion réussie !');
        navigate('/dashboard');
      }
    } catch (error: unknown) {
      console.error('Erreur validation MFA :', error);
      setFormError(getErrorMessage(error, 'Code MFA invalide. Réessayez.'));
      setCode('');
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <AuthShell>
      {isLoading && <BrandLoader fullscreen label="Vérification du code…" />}

      <div className="space-y-3">
        <span className="grid size-14 place-items-center rounded-2xl bg-primary/10 text-primary">
          <ShieldCheck className="size-7" />
        </span>
        <h1 className="font-display text-4xl font-bold">Vérification en 2 étapes</h1>
        <p className="text-muted-foreground">
          Entrez le code à 6 chiffres affiché dans votre application d'authentification.
          {email && <span className="mt-1 block text-sm">Compte : {email}</span>}
        </p>
      </div>

      {formError && (
        <div role="alert" className="mt-6 flex items-start gap-2.5 rounded-xl border border-destructive/30 bg-destructive/10 p-3 text-sm text-destructive">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" />
          <span>{formError}</span>
        </div>
      )}

      <form
        onSubmit={(e) => {
          e.preventDefault();
          void submit(code);
        }}
        className="mt-8 space-y-7"
      >
        <OtpInput value={code} onChange={setCode} autoFocus disabled={isLoading} onComplete={(v) => void submit(v)} />

        <Button type="submit" disabled={isLoading || code.length !== 6} className="btn-brand h-12 w-full rounded-xl text-base font-semibold">
          {isLoading && <LeafSpinner className="mr-2" />}
          Valider
        </Button>

        <Link to="/login" className="flex items-center justify-center gap-2 text-sm text-muted-foreground transition hover:text-foreground">
          <ArrowLeft className="size-4" />
          Retour à la connexion
        </Link>
      </form>
    </AuthShell>
  );
}
