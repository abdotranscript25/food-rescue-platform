import { useEffect, useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import { offerApi } from '@/api/offerApi';
import { productApi } from '@/api/productApi';
import { getErrorMessage } from '@/lib/errors';
import { useAuthStore } from '@/store/authStore';
import type { Offer, OfferWithDetails } from '@/types/offer';

interface OfferFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  offerToEdit?: OfferWithDetails | null;
}

// <input type="datetime-local"> attend l'heure LOCALE (et non UTC)
function toLocalInput(iso: string): string {
  const d = new Date(iso);
  d.setMinutes(d.getMinutes() - d.getTimezoneOffset());
  return d.toISOString().slice(0, 16);
}

export default function OfferFormDialog({ open, onOpenChange, offerToEdit }: OfferFormDialogProps) {
  const { id: userAuthId } = useAuthStore();
  const queryClient = useQueryClient();

  // 💡 L'ID du marchand est un UUID (String)
  const merchantId = userAuthId ? String(userAuthId) : '';

  const isEditing = !!offerToEdit;

  const [productId, setProductId] = useState<string>('');
  const [originalPrice, setOriginalPrice] = useState<number>(0);
  const [discountedPrice, setDiscountedPrice] = useState<number>(0);
  const [quantity, setQuantity] = useState<number>(1);
  const [expiresAt, setExpiresAt] = useState<string>('');
  const [submitted, setSubmitted] = useState(false);

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- le formulaire est réinitialisé à chaque ouverture
    setSubmitted(false);
    if (offerToEdit) {
      setProductId(offerToEdit.productId ? String(offerToEdit.productId) : '');
      setOriginalPrice(offerToEdit.originalPrice ?? 0);
      setDiscountedPrice(offerToEdit.discountedPrice ?? 0);
      setQuantity(offerToEdit.quantity ?? 1);
      setExpiresAt(offerToEdit.expiresAt ? toLocalInput(offerToEdit.expiresAt) : '');
    } else {
      setProductId('');
      setOriginalPrice(0);
      setDiscountedPrice(0);
      setQuantity(1);
      setExpiresAt('');
    }
  }, [offerToEdit, open]);

  // Seuls les produits du marchand connecté sont proposés (le catalogue des autres marchands ne le concerne pas)
  const { data: products = [] } = useQuery({
    queryKey: ['products', merchantId],
    queryFn: () => productApi.getProductsByMerchant(merchantId),
    enabled: !!merchantId && open,
  });

  const onError = (err: unknown) => toast.error(getErrorMessage(err, "Impossible d'enregistrer l'offre."));
  const onSuccess = async (message: string) => {
    toast.success(message);
    await queryClient.invalidateQueries({ queryKey: ['merchant-offers', merchantId] });
    onOpenChange(false);
  };

  const createMutation = useMutation({
    mutationFn: offerApi.createOffer,
    onSuccess: () => onSuccess('Offre créée avec succès.'),
    onError,
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, data }: { id: number; data: Partial<Offer> }) => offerApi.updateOffer(id, data),
    onSuccess: () => onSuccess('Offre mise à jour.'),
    onError,
  });

  const discountPercent = originalPrice > 0 && discountedPrice > 0 && discountedPrice < originalPrice
    ? Math.round(((originalPrice - discountedPrice) / originalPrice) * 100)
    : 0;

  const errors = useMemo(() => {
    const e: Record<string, string> = {};
    if (!productId) e.product = 'Choisissez un produit.';
    if (!(originalPrice > 0)) e.original = 'Prix invalide.';
    if (!(discountedPrice > 0)) e.discounted = 'Prix invalide.';
    else if (discountedPrice >= originalPrice) e.discounted = 'Le prix soldé doit être inférieur au prix original.';
    if (!(quantity >= 1)) e.quantity = 'Au moins 1 unité.';
    if (!expiresAt) e.expires = "Date d'expiration requise.";
    // eslint-disable-next-line react-hooks/purity -- la date courante sert à refuser une expiration dans le passé
    else if (!isEditing && new Date(expiresAt).getTime() <= Date.now()) e.expires = 'La date doit être dans le futur.';
    return e;
  }, [productId, originalPrice, discountedPrice, quantity, expiresAt, isEditing]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitted(true);
    if (Object.keys(errors).length > 0) return;

    const selectedProduct = products.find((p) => String(p.id) === productId);

    const payload: Partial<Offer> = {
      merchantId, // le serveur impose de toute façon l'identité du marchand connecté
      productId: Number(productId),
      title: selectedProduct?.name ?? offerToEdit?.title ?? 'Offre',
      description: selectedProduct?.description ?? offerToEdit?.description ?? null,
      originalPrice,
      discountedPrice,
      quantity,
      remainingQuantity: isEditing && offerToEdit ? offerToEdit.remainingQuantity : quantity,
      expiresAt: new Date(expiresAt).toISOString(),
    };

    if (isEditing && offerToEdit) {
      updateMutation.mutate({ id: offerToEdit.id, data: payload });
    } else {
      createMutation.mutate({ ...payload, status: 'AVAILABLE' });
    }
  };

  const isPending = createMutation.isPending || updateMutation.isPending;
  const fieldError = (key: string) =>
    submitted && errors[key] ? <p className="mt-1 text-xs text-destructive">{errors[key]}</p> : null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto rounded-3xl sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="font-display text-2xl">{isEditing ? "Modifier l'offre" : 'Nouvelle offre'}</DialogTitle>
          <DialogDescription>Publiez un panier anti-gaspillage à partir d'un produit de votre catalogue.</DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="space-y-5" noValidate>
          <div className="space-y-2">
            <Label htmlFor="product">Produit</Label>
            <select
              id="product"
              className="h-11 w-full rounded-xl border bg-card px-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-primary/15"
              value={productId}
              onChange={(e) => setProductId(e.target.value)}
            >
              <option value="">Sélectionner un produit</option>
              {products.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name}
                </option>
              ))}
            </select>
            {products.length === 0 && (
              <p className="text-xs text-muted-foreground">Vous n'avez pas encore de produit : créez-en un depuis « Mes produits ».</p>
            )}
            {fieldError('product')}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="original">Prix original (MAD)</Label>
              <Input id="original" type="number" step="0.01" min="0" className="h-11 rounded-xl" value={originalPrice || ''} onChange={(e) => setOriginalPrice(Number(e.target.value))} />
              {fieldError('original')}
            </div>
            <div className="space-y-2">
              <Label htmlFor="discounted">Prix soldé (MAD)</Label>
              <Input id="discounted" type="number" step="0.01" min="0" className="h-11 rounded-xl" value={discountedPrice || ''} onChange={(e) => setDiscountedPrice(Number(e.target.value))} />
              {fieldError('discounted')}
            </div>
          </div>

          {discountPercent > 0 && (
            <p className="rounded-xl bg-citrus/12 px-4 py-2.5 text-sm font-medium text-[oklch(0.5_0.13_55)] dark:text-citrus">
              Vos clients économisent {discountPercent} % sur ce panier.
            </p>
          )}

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="quantity">Quantité disponible</Label>
              <Input id="quantity" type="number" min={1} className="h-11 rounded-xl" value={quantity || ''} onChange={(e) => setQuantity(Number(e.target.value))} />
              {fieldError('quantity')}
            </div>
            <div className="space-y-2">
              <Label htmlFor="expires">Date d'expiration</Label>
              <Input id="expires" type="datetime-local" className="h-11 rounded-xl" value={expiresAt} onChange={(e) => setExpiresAt(e.target.value)} />
              {fieldError('expires')}
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button type="button" variant="outline" className="rounded-full" onClick={() => onOpenChange(false)}>
              Annuler
            </Button>
            <Button type="submit" className="btn-brand rounded-full px-6 font-semibold" disabled={isPending}>
              {isPending && <LeafSpinner className="mr-2" />}
              Enregistrer
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
