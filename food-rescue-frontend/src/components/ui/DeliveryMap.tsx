import { useEffect } from 'react';
import { MapContainer, TileLayer, Marker, Popup, useMap, Polyline } from 'react-leaflet';
import 'leaflet/dist/leaflet.css';
import L from 'leaflet';
import { Store, User } from 'lucide-react';
import { renderToString } from 'react-dom/server';

// Icône personnalisée pour le Marchand (Retrait)
const pickupIcon = L.divIcon({
  html: renderToString(<div className="bg-indigo-600 text-white p-1.5 rounded-full shadow-md border-2 border-white"><Store size={16} /></div>),
  className: 'custom-leaflet-icon',
  iconSize: [32, 32],
  iconAnchor: [16, 32],
});

// Icône personnalisée pour le Client (Livraison)
const deliveryIcon = L.divIcon({
  html: renderToString(<div className="bg-emerald-600 text-white p-1.5 rounded-full shadow-md border-2 border-white"><User size={16} /></div>),
  className: 'custom-leaflet-icon',
  iconSize: [32, 32],
  iconAnchor: [16, 32],
});

// Composant pour ajuster automatiquement la carte (zoom) pour voir les deux points
function FitBounds({ positions }: { positions: [number, number][] }) {
  const map = useMap();
  useEffect(() => {
    if (positions.length > 0) {
      const bounds = L.latLngBounds(positions);
      map.fitBounds(bounds, { padding: [50, 50] });
    }
  }, [positions, map]);
  return null;
}

interface DeliveryMapProps {
  pickupLat?: number | null;
  pickupLng?: number | null;
  deliveryLat?: number | null;
  deliveryLng?: number | null;
  className?: string; // ⬅️ AJOUT pour gérer la hauteur (ex: h-48 ou h-[500px])
}

export default function DeliveryMap({ pickupLat, pickupLng, deliveryLat, deliveryLng, className = 'h-48' }: DeliveryMapProps) {
  if (!pickupLat || !pickupLng || !deliveryLat || !deliveryLng) {
    return (
      <div className={`w-full bg-gray-100 rounded-xl flex items-center justify-center text-sm text-gray-500 border border-gray-200 ${className}`}>
        Coordonnées GPS manquantes pour cette course.
      </div>
    );
  }

  const pickupPos: [number, number] = [pickupLat, pickupLng];
  const deliveryPos: [number, number] = [deliveryLat, deliveryLng];
  const positions: [number, number][] = [pickupPos, deliveryPos];

  return (
    <div className={`w-full rounded-xl overflow-hidden border border-gray-200 shadow-sm relative z-0 ${className}`}>
      <MapContainer
        center={pickupPos}
        zoom={13}
        scrollWheelZoom={true} // On active le zoom pour le livreur
        style={{ height: '100%', width: '100%' }}
      >
        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
          url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
        />

        <Marker position={pickupPos} icon={pickupIcon}>
          <Popup>Retrait (Commerçant)</Popup>
        </Marker>

        <Marker position={deliveryPos} icon={deliveryIcon}>
          <Popup>Livraison (Client)</Popup>
        </Marker>

        <Polyline positions={positions} pathOptions={{ color: '#6366f1', dashArray: '5, 10', weight: 3 }} />
        <FitBounds positions={positions} />
      </MapContainer>
    </div>
  );
}