// Objet constant + type (au lieu d'un enum) : compatible avec "erasableSyntaxOnly" du tsconfig, et la syntaxe
// DeliveryStatus.PENDING / le type DeliveryStatus continuent de fonctionner partout.
export const DeliveryStatus = {
  PENDING: 'PENDING',
  ASSIGNED: 'ASSIGNED',
  PICKED_UP: 'PICKED_UP',
  DELIVERED: 'DELIVERED',
  CANCELLED: 'CANCELLED',
} as const;

export type DeliveryStatus = (typeof DeliveryStatus)[keyof typeof DeliveryStatus];

export interface Delivery {
  id: number;
  reservationId: number;
  consumerId: string;
  merchantId: string;
  driverId?: string;
  status: DeliveryStatus;
  pickupAddress?: string;
  deliveryAddress?: string;
  // Coordonnées utilisées par la carte (DeliveryMap)
  pickupLatitude?: number | null;
  pickupLongitude?: number | null;
  deliveryLatitude?: number | null;
  deliveryLongitude?: number | null;
  deliveryFee?: number;
  createdAt: string;
  assignedAt?: string;
  pickedUpAt?: string;
  deliveredAt?: string;
}
