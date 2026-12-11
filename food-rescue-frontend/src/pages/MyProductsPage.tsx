import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Image as ImageIcon, Package, Pencil, Plus, Search, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Skeleton } from '@/components/ui/skeleton';
import { Switch } from '@/components/ui/switch';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import ConfirmDialog from '@/components/common/ConfirmDialog';
import EmptyState from '@/components/common/EmptyState';
import PageHeader from '@/components/common/PageHeader';
import ImageUploadField from '@/components/products/ImageUploadField';
import { productApi } from '@/api/productApi';
import type { ProductRequest, ProductResponse } from '@/api/productApi';
import { getErrorMessage } from '@/lib/errors';
import { resolveImageUrl } from '@/lib/format';
import { stagger } from '@/lib/motion';
import { checkImageUrl, checkLabel, checkText } from '@/lib/validation';
import { useAuthStore } from '@/store/authStore';

const CATEGORIES = [
  { value: 'BOULANGERIE', label: 'Boulangerie' },
  { value: 'RESTAURANT', label: 'Restaurant' },
  { value: 'SUPERMARCHE', label: 'Supermarché' },
  { value: 'PIZZA', label: 'Pizza' },
  { value: 'PATISSERIE', label: 'Pâtisserie' },
  { value: 'AUTRE', label: 'Autre' },
];

const emptyForm = (merchantId: string): ProductRequest => ({
  name: '',
  description: '',
  category: 'BOULANGERIE',
  imageUrl: '',
  allergens: '',
  isPerishable: true,
  merchantId,
});

export default function MyProductsPage() {
  const queryClient = useQueryClient();
  const { id: userAuthId } = useAuthStore();
  const merchantId = userAuthId ? String(userAuthId) : '';

  const [searchTerm, setSearchTerm] = useState('');
  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editingProduct, setEditingProduct] = useState<ProductResponse | null>(null);
  const [toDelete, setToDelete] = useState<ProductResponse | null>(null);
  const [formData, setFormData] = useState<ProductRequest>(emptyForm(merchantId));
  const [formErrors, setFormErrors] = useState<Record<string, string>>({});

  // Toutes les requêtes passent par axiosClient : adresse de l'API configurable (VITE_API_URL) et cookie de session envoyé automatiquement
  const { data: products = [], isLoading, error } = useQuery({
    queryKey: ['products', merchantId],
    queryFn: () => productApi.getProductsByMerchant(merchantId),
    enabled: !!merchantId,
  });

  const closeDialog = () => {
    setIsDialogOpen(false);
    setEditingProduct(null);
    setFormData(emptyForm(merchantId));
    setFormErrors({});
  };

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['products', merchantId] });

  const createMutation = useMutation({
    mutationFn: (data: ProductRequest) => productApi.createProduct({ ...data, merchantId }),
    onSuccess: async () => {
      toast.success('Produit créé avec succès.');
      closeDialog();
      await refresh();
    },
    onError: (err: unknown) => toast.error(getErrorMessage(err, 'Création du produit impossible.')),
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, data }: { id: ProductResponse['id']; data: ProductRequest }) => productApi.updateProduct(id, { ...data, merchantId }),
    onSuccess: async () => {
      toast.success('Produit mis à jour.');
      closeDialog();
      await refresh();
    },
    onError: (err: unknown) => toast.error(getErrorMessage(err, 'Mise à jour impossible.')),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: ProductResponse['id']) => productApi.deleteProduct(id),
    onSuccess: async () => {
      toast.success('Produit supprimé.');
      setToDelete(null);
      await refresh();
    },
    onError: (err: unknown) => {
      setToDelete(null);
      toast.error(getErrorMessage(err, 'Suppression impossible.'));
    },
  });

  const openCreate = () => {
    setEditingProduct(null);
    setFormData(emptyForm(merchantId));
    setIsDialogOpen(true);
  };

  const openEdit = (product: ProductResponse) => {
    setEditingProduct(product);
    setFormData({
      name: product.name || '',
      description: product.description || '',
      category: product.category || 'BOULANGERIE',
      imageUrl: product.imageUrl || '',
      allergens: product.allergens || '',
      isPerishable: product.isPerishable ?? true,
      merchantId,
    });
    setIsDialogOpen(true);
  };

  // Contrôle des saisies avant envoi (le serveur refait les mêmes contrôles)
  const validateForm = (): Record<string, string> => {
    const errors: Record<string, string> = {};
    const name = checkLabel('Nom du produit', formData.name, 100, true);
    const description = checkText('Description', formData.description, 1000, false);
    const allergens = checkLabel('Allergènes', formData.allergens, 200, false);
    const imageUrl = checkImageUrl(formData.imageUrl);
    if (name) errors.name = name;
    if (description) errors.description = description;
    if (allergens) errors.allergens = allergens;
    if (imageUrl) errors.imageUrl = imageUrl;
    return errors;
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const errors = validateForm();
    setFormErrors(errors);
    if (Object.keys(errors).length > 0) return;
    if (editingProduct) {
      updateMutation.mutate({ id: editingProduct.id, data: formData });
    } else {
      createMutation.mutate(formData);
    }
  };

  const filteredProducts = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    return products.filter((p) => !q || p.name.toLowerCase().includes(q) || (p.category ?? '').toLowerCase().includes(q));
  }, [products, searchTerm]);

  const saving = createMutation.isPending || updateMutation.isPending;

  return (
    <div className="space-y-8">
      <PageHeader
        title="Mon catalogue"
        description="Les produits à partir desquels vous créez vos offres anti-gaspillage."
        actions={
          <Button onClick={openCreate} className="btn-brand h-11 rounded-full px-6 font-semibold">
            <Plus className="mr-2 size-4" />
            Ajouter un produit
          </Button>
        }
      />

      <div className="relative max-w-md">
        <Search className="absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input placeholder="Rechercher par nom ou catégorie…" value={searchTerm} onChange={(e) => setSearchTerm(e.target.value)} className="h-11 rounded-full bg-card pl-10" />
      </div>

      {isLoading && (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {Array.from({ length: 4 }).map((_, i) => (
            <div key={i} className="surface overflow-hidden">
              <Skeleton className="h-44 w-full rounded-none" />
              <div className="space-y-3 p-4">
                <Skeleton className="h-5 w-3/4" />
                <Skeleton className="h-3 w-full" />
              </div>
            </div>
          ))}
        </div>
      )}

      {error && !isLoading && (
        <EmptyState icon={Package} title="Impossible de charger vos produits" description="Vérifiez que le serveur est bien démarré, puis rechargez la page." />
      )}

      {!isLoading && !error && products.length === 0 && (
        <EmptyState
          icon={Package}
          title="Votre catalogue est vide"
          description="Ajoutez votre premier produit pour pouvoir publier des offres."
          action={
            <Button onClick={openCreate} className="btn-brand rounded-full px-6">
              <Plus className="mr-2 size-4" />
              Ajouter un produit
            </Button>
          }
        />
      )}

      {!isLoading && !error && filteredProducts.length > 0 && (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {filteredProducts.map((product, i) => {
            const image = resolveImageUrl(product.imageUrl);
            return (
              <article key={product.id} className="surface surface-lift reveal flex flex-col overflow-hidden" style={stagger(i)}>
                <div className="relative h-44 bg-muted">
                  {image ? (
                    <img
                      src={image}
                      alt={product.name}
                      loading="lazy"
                      className="size-full object-cover"
                      onError={(e) => {
                        (e.currentTarget as HTMLImageElement).style.display = 'none';
                      }}
                    />
                  ) : (
                    <div className="grid size-full place-items-center bg-gradient-to-br from-accent to-mint text-primary/60">
                      <ImageIcon className="size-8" />
                    </div>
                  )}
                  <span className="absolute left-3 top-3 rounded-full bg-card/90 px-3 py-1 text-xs font-semibold text-primary shadow-sm backdrop-blur">
                    {CATEGORIES.find((c) => c.value === product.category)?.label ?? product.category}
                  </span>
                </div>

                <div className="flex flex-1 flex-col justify-between gap-4 p-4">
                  <div>
                    <h3 className="line-clamp-1 font-display text-lg font-semibold">{product.name}</h3>
                    <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{product.description || 'Aucune description.'}</p>
                  </div>
                  <div className="flex gap-2">
                    <Button size="sm" variant="outline" className="flex-1 rounded-full" onClick={() => openEdit(product)}>
                      <Pencil className="mr-1.5 size-3.5" />
                      Modifier
                    </Button>
                    <Button
                      size="icon"
                      variant="outline"
                      className="size-9 rounded-full hover:border-destructive/40 hover:bg-destructive/10 hover:text-destructive"
                      onClick={() => setToDelete(product)}
                      aria-label={`Supprimer ${product.name}`}
                    >
                      <Trash2 className="size-3.5" />
                    </Button>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}

      <Dialog open={isDialogOpen} onOpenChange={(open) => (open ? setIsDialogOpen(true) : closeDialog())}>
        <DialogContent className="max-h-[90vh] overflow-y-auto rounded-3xl sm:max-w-lg">
          <DialogHeader>
            <DialogTitle className="font-display text-2xl">{editingProduct ? 'Modifier le produit' : 'Nouveau produit'}</DialogTitle>
            <DialogDescription>Ces informations sont reprises dans toutes les offres créées avec ce produit.</DialogDescription>
          </DialogHeader>

          <form onSubmit={handleSubmit} className="space-y-5">
            <div className="space-y-2">
              <Label htmlFor="name">Nom du produit</Label>
              <Input id="name" required maxLength={100} className="h-11 rounded-xl" value={formData.name} onChange={(e) => setFormData({ ...formData, name: e.target.value })} placeholder="Ex : Panier boulangerie surprise" />
              {formErrors.name && <p className="text-xs text-destructive">{formErrors.name}</p>}
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div className="space-y-2">
                <Label htmlFor="category">Catégorie</Label>
                <select
                  id="category"
                  value={formData.category}
                  onChange={(e) => setFormData({ ...formData, category: e.target.value })}
                  className="h-11 w-full rounded-xl border bg-card px-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-primary/15"
                >
                  {CATEGORIES.map((c) => (
                    <option key={c.value} value={c.value}>
                      {c.label}
                    </option>
                  ))}
                </select>
              </div>
              <div className="space-y-2">
                <Label htmlFor="allergens">Allergènes</Label>
                <Input id="allergens" maxLength={200} className="h-11 rounded-xl" value={formData.allergens ?? ''} onChange={(e) => setFormData({ ...formData, allergens: e.target.value })} placeholder="Ex : gluten, lait" />
                {formErrors.allergens && <p className="text-xs text-destructive">{formErrors.allergens}</p>}
              </div>
            </div>

            <div className="space-y-2">
              <Label htmlFor="description">Description</Label>
              <textarea
                id="description"
                rows={3}
                className="w-full rounded-xl border bg-card px-4 py-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-primary/15"
                value={formData.description}
                onChange={(e) => setFormData({ ...formData, description: e.target.value })}
                placeholder="Détails sur le produit…"
                maxLength={1000}
              />
              {formErrors.description && <p className="text-xs text-destructive">{formErrors.description}</p>}
            </div>

            <div className="space-y-2">
              <Label>Image du produit</Label>
              <ImageUploadField value={formData.imageUrl ?? ''} onChange={(url) => setFormData({ ...formData, imageUrl: url })} error={formErrors.imageUrl} />
            </div>

            <div className="flex items-center justify-between rounded-2xl bg-muted/60 p-4">
              <div>
                <Label htmlFor="perishable-switch" className="text-sm font-semibold">
                  Produit périssable
                </Label>
                <p className="text-xs text-muted-foreground">Ce produit a une date de durabilité courte.</p>
              </div>
              <Switch id="perishable-switch" checked={Boolean(formData.isPerishable)} onCheckedChange={(checked) => setFormData({ ...formData, isPerishable: checked })} />
            </div>

            <DialogFooter className="gap-2 pt-2 sm:gap-2">
              <Button type="button" variant="outline" className="rounded-full" onClick={closeDialog}>
                Annuler
              </Button>
              <Button type="submit" className="btn-brand rounded-full px-6 font-semibold" disabled={saving}>
                {saving && <LeafSpinner className="mr-2" />}
                {editingProduct ? 'Mettre à jour' : 'Créer le produit'}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={toDelete !== null}
        onOpenChange={(open) => !open && setToDelete(null)}
        title="Supprimer ce produit ?"
        description={`« ${toDelete?.name ?? ''} » sera retiré de votre catalogue. Les offres existantes ne sont pas supprimées.`}
        confirmLabel="Supprimer"
        destructive
        loading={deleteMutation.isPending}
        onConfirm={() => toDelete && deleteMutation.mutate(toDelete.id)}
      />
    </div>
  );
}
