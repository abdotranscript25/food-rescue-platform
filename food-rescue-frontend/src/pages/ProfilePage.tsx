import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, CheckCircle2, KeyRound, Lock, LogOut, MapPin, Save, ShieldCheck } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import MapPicker from '@/components/ui/MapPicker'; // ⬅️ AJOUT
import { LeafSpinner } from '@/components/brand/BrandLoader';
import FilterTabs from '@/components/common/FilterTabs';
import PasswordStrength from '@/components/common/PasswordStrength';
import axiosClient from '@/api/axiosClient';
import { userApi } from '@/api/userApi';
import { useAuth } from '@/hooks/useAuth';
import { getErrorMessage } from '@/lib/errors';
import { initials } from '@/lib/format';
import { checkLabel, checkName } from '@/lib/validation';
import { hasRole, roleLabel } from '@/lib/roles';
import { cn } from '@/lib/utils';
import { useAuthStore } from '@/store/authStore';

type Tab = 'INFO' | 'SECURITY';

const MIN_PASSWORD = 6; // même règle que le serveur (app.password.min-length)

function Alert({ kind, children }: { kind: 'error' | 'success'; children: React.ReactNode }) {
  return (
    <div
      role={kind === 'error' ? 'alert' : 'status'}
      className={cn(
        'flex items-start gap-2.5 rounded-xl border p-3 text-sm',
        kind === 'error' ? 'border-destructive/30 bg-destructive/10 text-destructive' : 'border-primary/30 bg-primary/10 text-primary'
      )}
    >
      {kind === 'error' ? <AlertTriangle className="mt-0.5 size-4 shrink-0" /> : <CheckCircle2 className="mt-0.5 size-4 shrink-0" />}
      <span>{children}</span>
    </div>
  );
}

export default function ProfilePage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const authState = useAuthStore();
  const { logout } = useAuth();

  const [tab, setTab] = useState<Tab>('INFO');
  const [firstName, setFirstName] = useState(authState.firstName || '');
  const [lastName, setLastName] = useState(authState.lastName || '');
  const email = authState.email || '';

  // ⬇️ AJOUT : États pour la géolocalisation
  const [latitude, setLatitude] = useState<number | null>(null);
  const [longitude, setLongitude] = useState<number | null>(null);
  const [selectedAddress, setSelectedAddress] = useState<string>(''); // ⬅️ AJOUT : Adresse unifiée
  // ----------------------------------

  const role = authState.role || 'CONSUMER';
  const isMfaEnabled = Boolean(authState.mfaEnabled);

  const [profileSuccess, setProfileSuccess] = useState('');
  const [profileError, setProfileError] = useState('');

  const [oldPassword, setOldPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordSuccess, setPasswordSuccess] = useState('');
  const [passwordError, setPasswordError] = useState('');

  // Synchroniser les champs si le store change
  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- synchronisation volontaire avec le store
    setFirstName(authState.firstName || '');
    setLastName(authState.lastName || '');
  }, [authState.firstName, authState.lastName]);

  // Récupérer les coordonnées existantes au chargement (profil complet : c'est le vôtre)
  const { data: profile } = useQuery({
    queryKey: ['profile', authState.id],
    queryFn: () => userApi.getProfileById(authState.id as string),
    enabled: !!authState.id,
    retry: false,
  });

  useEffect(() => {
    if (!profile) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect -- initialisation du formulaire depuis le profil chargé
    setLatitude(profile.latitude ?? null);
    setLongitude(profile.longitude ?? null);
    setSelectedAddress(profile.address ?? '');
  }, [profile]);

  const hasLocation = latitude !== null && longitude !== null;

  // 💡 MISE À JOUR DU PROFIL (Nom/Prénom + Coordonnées)
  const saveProfile = useMutation({
    mutationFn: async () => {
      // 1. Mise à jour dans le user-service (Prénom, Nom + Géolocalisation + adresse)
      await axiosClient.put('/api/users/profiles/profile', {
        firstName,
        lastName,
        latitude,
        longitude,
        address: selectedAddress,
      });
      // 2. Synchronisation dans auth-service
      await axiosClient.put('/api/auth/update-profile', { firstName, lastName });
    },
    onSuccess: async () => {
      // 3. Mise à jour du Store Zustand (le persist met à jour le localStorage automatiquement)
      authState.setAuth({
        id: authState.id!,
        email: authState.email!,
        role: authState.role!,
        firstName,
        lastName,
        mfaEnabled: authState.mfaEnabled,
      });
      setProfileError('');
      setProfileSuccess('Vos informations ont été mises à jour avec succès.');
      toast.success('Profil mis à jour');
      await queryClient.invalidateQueries({ queryKey: ['profile', authState.id] });
    },
    onError: (err: unknown) => {
      setProfileSuccess('');
      setProfileError(getErrorMessage(err, 'Erreur lors de la mise à jour du profil.'));
    },
  });

  // GESTION DU CHANGEMENT DE MOT DE PASSE
  const changePassword = useMutation({
    mutationFn: () => axiosClient.put('/api/auth/update-password', { oldPassword, newPassword }),
    onSuccess: () => {
      setPasswordError('');
      setPasswordSuccess('Votre mot de passe a été mis à jour avec succès.');
      toast.success('Mot de passe mis à jour');
      setOldPassword('');
      setNewPassword('');
      setConfirmPassword('');
    },
    onError: (err: unknown) => {
      setPasswordSuccess('');
      setPasswordError(getErrorMessage(err, 'Erreur lors de la mise à jour du mot de passe.'));
    },
  });

  const handlePasswordChange = (e: React.FormEvent) => {
    e.preventDefault();
    setPasswordSuccess('');
    setPasswordError('');

    if (newPassword !== confirmPassword) {
      setPasswordError('Les nouveaux mots de passe ne correspondent pas.');
      return;
    }
    if (newPassword.length < MIN_PASSWORD) {
      setPasswordError(`Le nouveau mot de passe doit contenir au moins ${MIN_PASSWORD} caractères.`);
      return;
    }
    changePassword.mutate();
  };

  const completeness = [
    { label: 'Identité', done: Boolean(firstName && lastName) },
    { label: 'Localisation', done: hasLocation },
    { label: 'Double authentification', done: isMfaEnabled },
  ];
  const score = Math.round((completeness.filter((c) => c.done).length / completeness.length) * 100);

  return (
    <div className="mx-auto max-w-4xl space-y-8">
      <section className="relative overflow-hidden rounded-[2rem] bg-forest p-7 text-white shadow-xl sm:p-9">
        <div className="absolute inset-0 bg-brand-gradient opacity-90" />
        <span className="absolute -right-14 -top-16 size-64 animate-glow rounded-full bg-lime/30 blur-3xl" />
        <div className="relative flex flex-col gap-6 sm:flex-row sm:items-center">
          <span className="grid size-24 shrink-0 place-items-center rounded-3xl bg-white/15 font-display text-4xl font-bold ring-1 ring-white/30 backdrop-blur">
            {initials(firstName, lastName)}
          </span>
          <div className="min-w-0 flex-1 space-y-1">
            <span className="inline-block rounded-full bg-white/15 px-3 py-1 text-xs font-semibold backdrop-blur">{roleLabel(role)}</span>
            <h1 className="font-display text-3xl font-bold sm:text-4xl">
              {firstName} {lastName}
            </h1>
            <p className="truncate text-sm text-white/80">{email}</p>
          </div>
          <div className="w-full space-y-2 sm:w-52">
            <div className="flex items-center justify-between text-xs font-medium text-white/85">
              <span>Profil complété</span>
              <span>{score}%</span>
            </div>
            <div className="h-2 overflow-hidden rounded-full bg-white/20">
              <div className="h-full rounded-full bg-lime transition-[width] duration-700" style={{ width: `${score}%` }} />
            </div>
          </div>
        </div>
      </section>

      <FilterTabs<Tab>
        value={tab}
        onChange={setTab}
        tabs={[
          { value: 'INFO', label: 'Informations' },
          { value: 'SECURITY', label: 'Sécurité' },
        ]}
      />

      {tab === 'INFO' && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            setProfileSuccess('');
            setProfileError('');
            const problem = checkName('Prénom', firstName) ?? checkName('Nom', lastName) ?? checkLabel('Adresse', selectedAddress, 200, false);
            if (problem) {
              setProfileError(problem);
              return;
            }
            saveProfile.mutate();
          }}
          className="surface space-y-6 p-6 sm:p-8"
        >
          <div className="grid gap-5 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="firstName">Prénom</Label>
              <Input id="firstName" required value={firstName} onChange={(e) => setFirstName(e.target.value)} className="h-12 rounded-xl bg-card" />
            </div>
            <div className="space-y-2">
              <Label htmlFor="lastName">Nom</Label>
              <Input id="lastName" required value={lastName} onChange={(e) => setLastName(e.target.value)} className="h-12 rounded-xl bg-card" />
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="email">Adresse e-mail</Label>
            <Input id="email" type="email" readOnly value={email} className="h-12 cursor-not-allowed rounded-xl bg-muted text-muted-foreground" title="Le changement d'email n'est pas disponible pour le moment." />
            <p className="text-xs text-muted-foreground">Le changement d'adresse e-mail n'est pas disponible pour le moment.</p>
          </div>

          {/* ⬇️ AJOUT : Section Géolocalisation */}
          <div className="space-y-3">
            <div className="flex items-center gap-2">
              <MapPin className="size-4 text-primary" />
              <h2 className="font-display text-lg font-semibold">Localisation exacte</h2>
              {hasLocation && <span className="rounded-full bg-primary/12 px-2.5 py-0.5 text-xs font-semibold text-primary">Enregistrée</span>}
            </div>
            <p className="text-sm text-muted-foreground">
              {hasRole(role, 'MERCHANT')
                ? 'Placez le curseur sur votre boutique pour que les livreurs puissent la trouver.'
                : 'Placez le curseur sur votre adresse de livraison. Elle n\'est partagée qu\'avec le livreur de votre commande.'}
            </p>
            <MapPicker
              initialPosition={latitude !== null && longitude !== null ? { lat: latitude, lng: longitude } : undefined}
              onLocationSelect={(lat: number, lng: number, address?: string) => {
                setLatitude(lat);
                setLongitude(lng);
                if (address) setSelectedAddress(address); // ⬅️ AJOUT : Mise à jour de l'adresse
              }}
            />
          </div>
          {/* ---------------------------------- */}

          {profileError && <Alert kind="error">{profileError}</Alert>}
          {profileSuccess && <Alert kind="success">{profileSuccess}</Alert>}

          <Button type="submit" disabled={saveProfile.isPending} className="btn-brand h-12 w-full rounded-xl text-base font-semibold sm:w-auto sm:px-8">
            {saveProfile.isPending ? <LeafSpinner className="mr-2" /> : <Save className="mr-2 size-4" />}
            Enregistrer les modifications
          </Button>
        </form>
      )}

      {tab === 'SECURITY' && (
        <div className="space-y-6">
          <section className="surface flex flex-col gap-4 p-6 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-center gap-4">
              <span className={cn('grid size-12 shrink-0 place-items-center rounded-2xl', isMfaEnabled ? 'bg-primary/12 text-primary' : 'bg-citrus/15 text-citrus')}>
                <ShieldCheck className="size-6" />
              </span>
              <div>
                <p className="font-semibold">Double authentification</p>
                <p className="text-sm text-muted-foreground">{isMfaEnabled ? 'Activée : un code est demandé à chaque connexion.' : 'Désactivée : activez-la pour mieux protéger votre compte.'}</p>
              </div>
            </div>
            <Button variant="outline" className="rounded-full" onClick={() => navigate('/security')}>
              <KeyRound className="mr-2 size-4" />
              {isMfaEnabled ? 'Gérer' : 'Activer'}
            </Button>
          </section>

          <form onSubmit={handlePasswordChange} className="surface space-y-5 p-6 sm:p-8">
            <h2 className="flex items-center gap-2 font-display text-lg font-semibold">
              <Lock className="size-4 text-primary" />
              Modifier le mot de passe
            </h2>

            <div className="space-y-2">
              <Label htmlFor="oldPassword">Ancien mot de passe</Label>
              <Input id="oldPassword" type="password" required autoComplete="current-password" value={oldPassword} onChange={(e) => setOldPassword(e.target.value)} placeholder="••••••••" className="h-12 rounded-xl bg-card" />
            </div>
            <div className="grid gap-5 sm:grid-cols-2">
              <div className="space-y-2">
                <Label htmlFor="newPassword">Nouveau mot de passe</Label>
                <Input id="newPassword" type="password" required autoComplete="new-password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} placeholder="••••••••" className="h-12 rounded-xl bg-card" />
              </div>
              <div className="space-y-2">
                <Label htmlFor="confirmPassword">Confirmer</Label>
                <Input id="confirmPassword" type="password" required autoComplete="new-password" value={confirmPassword} onChange={(e) => setConfirmPassword(e.target.value)} placeholder="••••••••" className="h-12 rounded-xl bg-card" />
              </div>
            </div>
            <PasswordStrength password={newPassword} />

            {passwordError && <Alert kind="error">{passwordError}</Alert>}
            {passwordSuccess && <Alert kind="success">{passwordSuccess}</Alert>}

            <Button type="submit" disabled={changePassword.isPending} className="btn-brand h-12 rounded-xl px-8 text-base font-semibold">
              {changePassword.isPending && <LeafSpinner className="mr-2" />}
              Mettre à jour le mot de passe
            </Button>
          </form>

          <section className="surface flex flex-col gap-3 p-6 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="font-semibold">Se déconnecter</p>
              <p className="text-sm text-muted-foreground">Ferme votre session sur cet appareil.</p>
            </div>
            <Button variant="outline" className="rounded-full text-destructive hover:bg-destructive/10 hover:text-destructive" onClick={() => void logout()}>
              <LogOut className="mr-2 size-4" />
              Déconnexion
            </Button>
          </section>
        </div>
      )}
    </div>
  );
}
