import { useState, useEffect, useRef } from 'react';
import { MapContainer, TileLayer, Marker, Circle, useMapEvents } from 'react-leaflet';
import 'leaflet/dist/leaflet.css';
import L from 'leaflet';
import { Button } from '@/components/ui/button';
import { LocateFixed, Loader2, Search } from 'lucide-react';

// ⚠️ Correction obligatoire pour que l'icône du marqueur s'affiche avec Vite
import icon from 'leaflet/dist/images/marker-icon.png';
import iconShadow from 'leaflet/dist/images/marker-shadow.png';

// ⬇️ CORRIGÉ : const au lieu de let
const DefaultIcon = L.icon({
    iconUrl: icon,
    shadowUrl: iconShadow,
    iconSize: [25, 41],
    iconAnchor: [12, 41]
});
L.Marker.prototype.options.icon = DefaultIcon;

// ⬇️ AJOUT : Paramètres de la géolocalisation / recherche d'adresse
const GOOD_ACCURACY_METERS = 30;      // En dessous : on arrête le suivi (position fiable)
const WATCH_DURATION_MS = 15000;      // Durée maximale du suivi GPS
const SEARCH_COUNTRY_CODES = 'ma';    // Limite la recherche d'adresse au Maroc ('' = monde entier)
// ----------------------------------

// ⬇️ MODIFIÉ : onLocationSelect accepte maintenant une adresse optionnelle
interface MapPickerProps {
  initialPosition?: { lat: number; lng: number };
  onLocationSelect: (lat: number, lng: number, address?: string) => void;
}

// ⬇️ AJOUT : Props supplémentaires du marqueur interne
interface LocationMarkerProps extends MapPickerProps {
  onAccuracyChange?: (accuracy: number | null) => void;
  onManualSelect?: () => void;
}

interface SearchResult {
  place_id: number;
  display_name: string;
  lat: string;
  lon: string;
}
// ----------------------------------

// ⬇️ AJOUT : Lecture des coordonnées, liens Google Maps et Plus Codes (aucune dépendance externe)
interface LatLngLiteral {
  lat: number;
  lng: number;
}

const isValidLatLng = (lat: number, lng: number): boolean =>
  Number.isFinite(lat) && Number.isFinite(lng) && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;

// Ex : "31.6295, -7.9811" ou "31.6295 -7.9811"
function parseCoordinates(input: string): LatLngLiteral | null {
  const m = input.match(/^\s*(-?\d{1,3}(?:\.\d+)?)\s*[,;\s]\s*(-?\d{1,3}(?:\.\d+)?)\s*$/);
  if (!m) return null;
  const lat = parseFloat(m[1]);
  const lng = parseFloat(m[2]);
  return isValidLatLng(lat, lng) ? { lat, lng } : null;
}

// Ex : https://www.google.com/maps/place/.../@31.6295,-7.9811,17z/...
function parseGoogleMapsLink(input: string): LatLngLiteral | null {
  let text = input;
  try {
    text = decodeURIComponent(input);
  } catch {
    // On garde le texte brut si le décodage échoue
  }
  const patterns = [
    /!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)/, // Épingle exacte du lieu
    /@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)/, // Centre de la vue
    /[?&](?:q|ll|query|destination|center)=(-?\d+(?:\.\d+)?)[,\s+]+(-?\d+(?:\.\d+)?)/,
  ];
  for (const pattern of patterns) {
    const m = text.match(pattern);
    if (m) {
      const lat = parseFloat(m[1]);
      const lng = parseFloat(m[2]);
      if (isValidLatLng(lat, lng)) return { lat, lng };
    }
  }
  return null;
}

const isShortMapsLink = (input: string): boolean => /(maps\.app\.goo\.gl|goo\.gl\/maps)/i.test(input);

// Plus Codes (Open Location Code, Apache 2.0, gratuit, sans clé API)
const OLC_ALPHABET = '23456789CFGHJMPQRVWX';
const OLC_PAIR_RESOLUTIONS = [20, 1, 0.05, 0.0025, 0.000125];

function isPlusCode(code: string): boolean {
  const c = code.toUpperCase();
  const sep = c.indexOf('+');
  if (sep < 2 || sep !== c.lastIndexOf('+') || sep > 8 || sep % 2 === 1) return false;
  if (c.length - sep - 1 < 2) return false;
  return c.split('').every((ch) => ch === '+' || OLC_ALPHABET.includes(ch));
}

// Décode un Plus Code complet (ex : 8CGRJXW6+4H) vers son centre
function decodeFullPlusCode(code: string): LatLngLiteral | null {
  const c = code.toUpperCase().replace('+', '');
  let lat = -90;
  let lng = -180;
  let latCell = 0;
  let lngCell = 0;
  const pairLen = Math.min(c.length, 10);
  for (let i = 0; i < pairLen; i += 2) {
    const res = OLC_PAIR_RESOLUTIONS[i / 2];
    lat += OLC_ALPHABET.indexOf(c[i]) * res;
    lng += OLC_ALPHABET.indexOf(c[i + 1]) * res;
    latCell = res;
    lngCell = res;
  }
  for (let i = 10; i < c.length; i++) {
    latCell /= 5;
    lngCell /= 4;
    const d = OLC_ALPHABET.indexOf(c[i]);
    lat += Math.floor(d / 4) * latCell;
    lng += (d % 4) * lngCell;
  }
  const result = { lat: lat + latCell / 2, lng: lng + lngCell / 2 };
  return isValidLatLng(result.lat, result.lng) ? result : null;
}

// Début de code (2 à 6 caractères) correspondant à une position de référence
function plusCodePrefix(lat: number, lng: number, length: number): string {
  let la = Math.min(Math.max(lat, -90), 90) + 90;
  let lo = (((lng + 180) % 360) + 360) % 360;
  let out = '';
  for (let i = 0; i < length / 2; i++) {
    const res = OLC_PAIR_RESOLUTIONS[i];
    const dLat = Math.min(Math.floor(la / res), 19);
    const dLng = Math.min(Math.floor(lo / res), 19);
    out += OLC_ALPHABET[dLat] + OLC_ALPHABET[dLng];
    la -= dLat * res;
    lo -= dLng * res;
  }
  return out;
}

// Reconstitue un Plus Code court (ex : JXW6+4H) à partir d'une position de référence proche
function recoverShortPlusCode(shortCode: string, ref: LatLngLiteral): LatLngLiteral | null {
  const c = shortCode.toUpperCase();
  const padding = 8 - c.indexOf('+');
  const resolution = Math.pow(20, 2 - padding / 2);
  const half = resolution / 2;
  const area = decodeFullPlusCode(plusCodePrefix(ref.lat, ref.lng, padding) + c);
  if (!area) return null;
  let { lat, lng } = area;
  if (ref.lat + half < lat && lat - resolution >= -90) lat -= resolution;
  else if (ref.lat - half > lat && lat + resolution <= 90) lat += resolution;
  if (ref.lng + half < lng) lng -= resolution;
  else if (ref.lng - half > lng) lng += resolution;
  return isValidLatLng(lat, lng) ? { lat, lng } : null;
}

// Ex : "JXW6+4H Marrakech" ou "8CGRJXW6+4H"
function parsePlusCodeInput(input: string): { code: string; locality: string } | null {
  const m = input.match(/^([A-Za-z0-9]+\+[A-Za-z0-9]*)[,\s]*(.*)$/);
  if (!m || !isPlusCode(m[1])) return null;
  return { code: m[1].toUpperCase(), locality: m[2].trim() };
}
// ----------------------------------

// ⬇️ AJOUT : Fonction utilitaire pour le Reverse Geocoding (OpenStreetMap)
const fetchAddressFromCoords = async (lat: number, lng: number): Promise<string | undefined> => {
  try {
    const res = await fetch(`https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=${lat}&lon=${lng}&accept-language=fr`);
    if (!res.ok) return undefined;
    const data = await res.json();
    return data.display_name;
  } catch (error) {
    console.error("Erreur reverse geocoding:", error);
    return undefined;
  }
};
// ----------------------------------

// Composant interne pour gérer les clics et le déplacement du marqueur
function LocationMarker({ onLocationSelect, initialPosition, onAccuracyChange, onManualSelect }: LocationMarkerProps) {
  const [position, setPosition] = useState<L.LatLng | null>(
    initialPosition ? L.latLng(initialPosition.lat, initialPosition.lng) : null
  );
  // ⬇️ AJOUT : Précision (en mètres) de la dernière position GPS, null si position manuelle
  const [accuracy, setAccuracy] = useState<number | null>(null);
  const positionRef = useRef<L.LatLng | null>(position);

  // ⬇️ CORRIGÉ : Déplacé dans un useEffect pour satisfaire React (pas de mutation de ref pendant le rendu)
  useEffect(() => {
    positionRef.current = position;
  }, [position]);
  // ----------------------------------

  const map = useMapEvents({
    click(e) {
      setPosition(e.latlng);
      setAccuracy(null); // ⬅️ AJOUT : position manuelle = plus de cercle de précision
      onManualSelect?.(); // ⬅️ AJOUT : l'utilisateur reprend la main, on coupe le suivi GPS
      // ⬇️ MODIFIÉ : Récupération de l'adresse
      fetchAddressFromCoords(e.latlng.lat, e.latlng.lng).then(addr => {
        onLocationSelect(e.latlng.lat, e.latlng.lng, addr);
      });
    },
  });

  // ⬇️ AJOUT : Prévenir le parent quand la précision change (pour l'affichage)
  useEffect(() => {
    onAccuracyChange?.(accuracy);
  }, [accuracy]); // eslint-disable-line react-hooks/exhaustive-deps

  // ⬇️ AJOUT : Charger la position enregistrée quand elle arrive après le premier rendu
  useEffect(() => {
    if (!initialPosition) return;
    const latlng = L.latLng(initialPosition.lat, initialPosition.lng);
    const current = positionRef.current;
    if (current && current.lat === latlng.lat && current.lng === latlng.lng) return;
    setPosition(latlng);
    map.setView(latlng, 16);
  }, [initialPosition?.lat, initialPosition?.lng]); // eslint-disable-line react-hooks/exhaustive-deps
  // ----------------------------------

  // Fonction pour écouter le bouton "Ma position"
  // ⬇️ MODIFIÉ : l'écouteur est maintenant dans un useEffect avec nettoyage
  // (avant, un nouvel écouteur était ajouté à chaque rendu)
  useEffect(() => {
    const handler = ((e: CustomEvent) => {
      const latlng = L.latLng(e.detail.lat, e.detail.lng);
      const acc: number | null = typeof e.detail.accuracy === 'number' ? e.detail.accuracy : null;
      setPosition(latlng);
      setAccuracy(acc);
      // Zoom adapté à la précision : plus la position est floue, plus on dézoome
      const zoom = acc === null ? 17 : acc > 1000 ? 13 : acc > 200 ? 15 : 17;
      map.flyTo(latlng, zoom); // Zoom automatique sur la position
    }) as EventListener;
    window.addEventListener('updateMapLocation', handler);
    return () => window.removeEventListener('updateMapLocation', handler);
  }, [map]);
  // ----------------------------------

  return position === null ? null : (
    <>
      {/* ⬇️ AJOUT : Cercle de précision */}
      {accuracy !== null && (
        <Circle
          center={position}
          radius={accuracy}
          pathOptions={{ color: '#4f46e5', fillColor: '#6366f1', fillOpacity: 0.12, weight: 1 }}
        />
      )}
      {/* ---------------------------------- */}
      <Marker
        position={position}
        draggable={true}
        eventHandlers={{
          dragend: (e) => {
            const marker = e.target;
            const newPos = marker.getLatLng();
            setPosition(newPos);
            setAccuracy(null); // ⬅️ AJOUT
            onManualSelect?.(); // ⬅️ AJOUT
            // ⬇️ MODIFIÉ : Récupération de l'adresse
            fetchAddressFromCoords(newPos.lat, newPos.lng).then(addr => {
              onLocationSelect(newPos.lat, newPos.lng, addr);
            });
          }
        }}
      />
    </>
  );
}

export default function MapPicker({ initialPosition, onLocationSelect }: MapPickerProps) {
  const [isLocating, setIsLocating] = useState(false);

  // ⬇️ AJOUT : États précision / erreurs / recherche d'adresse
  const [accuracy, setAccuracy] = useState<number | null>(null);
  const [geoError, setGeoError] = useState('');
  const [query, setQuery] = useState('');
  const [isSearching, setIsSearching] = useState(false);
  const [searchError, setSearchError] = useState('');
  const [results, setResults] = useState<SearchResult[]>([]);
  const watchIdRef = useRef<number | null>(null);
  const timeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const bestAccuracyRef = useRef<number>(Infinity);
  const lastLocationRef = useRef<LatLngLiteral | null>(null); // ⬅️ AJOUT : référence pour les Plus Codes courts
  // ----------------------------------

  // Coordonnées par défaut (Marrakech)
  const defaultCenter: [number, number] = initialPosition
    ? [initialPosition.lat, initialPosition.lng]
    : [31.6295, -7.9811];

  // ⬇️ AJOUT : Arrêt propre du suivi GPS
  const stopLocating = () => {
    if (watchIdRef.current !== null) {
      navigator.geolocation.clearWatch(watchIdRef.current);
      watchIdRef.current = null;
    }
    if (timeoutRef.current !== null) {
      clearTimeout(timeoutRef.current);
      timeoutRef.current = null;
    }
    setIsLocating(false);
  };

  // Nettoyage au démontage du composant
  useEffect(() => {
    return () => {
      if (watchIdRef.current !== null && navigator.geolocation) {
        navigator.geolocation.clearWatch(watchIdRef.current);
      }
      if (timeoutRef.current !== null) clearTimeout(timeoutRef.current);
    };
  }, []);

  // Envoie une position à la carte et au parent
  const applyLocation = (lat: number, lng: number, acc: number | null, address?: string) => {
    lastLocationRef.current = { lat, lng };
    window.dispatchEvent(new CustomEvent('updateMapLocation', {
      detail: { lat, lng, accuracy: acc }
    }));
    onLocationSelect(lat, lng, address); // ⬅️ MODIFIÉ : Ajout de l'adresse
  };
  // ----------------------------------

  // Fonction pour récupérer la position GPS de l'utilisateur
  // ⬇️ MODIFIÉ : watchPosition (on garde la meilleure précision) au lieu de getCurrentPosition
  const handleGetCurrentLocation = () => {
    if (!navigator.geolocation) {
      setGeoError("La géolocalisation n'est pas supportée par votre navigateur.");
      return;
    }

    stopLocating();
    setGeoError('');
    bestAccuracyRef.current = Infinity;
    setIsLocating(true);

    watchIdRef.current = navigator.geolocation.watchPosition(
      (position) => {
        const { latitude, longitude, accuracy: acc } = position.coords;

        // On ignore les lectures moins précises que la meilleure déjà obtenue
        if (acc >= bestAccuracyRef.current) return;
        bestAccuracyRef.current = acc;

        // On met à jour la carte et on notifie le parent
        // ⬇️ MODIFIÉ : Récupération de l'adresse
        fetchAddressFromCoords(latitude, longitude).then(addr => {
          applyLocation(latitude, longitude, acc, addr);
        });

        // Position assez précise : on arrête le suivi
        if (acc <= GOOD_ACCURACY_METERS) stopLocating();
      },
      (error) => {
        console.error("Erreur de géolocalisation:", error);
        // Un timeout alors qu'on a déjà une position n'est pas bloquant
        if (error.code === error.TIMEOUT && bestAccuracyRef.current !== Infinity) return;
        if (error.code === error.PERMISSION_DENIED) {
          setGeoError("Accès à la position refusé. Autorisez la localisation dans votre navigateur, ou utilisez la recherche d'adresse.");
        } else if (error.code === error.POSITION_UNAVAILABLE) {
          setGeoError("Position indisponible. Activez la localisation de votre appareil, ou utilisez la recherche d'adresse.");
        } else {
          setGeoError("Délai dépassé. Réessayez, ou utilisez la recherche d'adresse.");
        }
        stopLocating();
      },
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 } // Meilleure précision possible (GPS), jamais de position en cache
    );

    // Arrêt automatique après quelques secondes
    timeoutRef.current = setTimeout(() => {
      const hadPosition = bestAccuracyRef.current !== Infinity;
      stopLocating();
      if (!hadPosition) {
        setGeoError("Impossible d'obtenir votre position. Utilisez la recherche d'adresse ou cliquez sur la carte.");
      }
    }, WATCH_DURATION_MS);
  };

  // ⬇️ AJOUT : Recherche d'adresse (Nominatim / OpenStreetMap)
  // Interroge Nominatim et renvoie les résultats (lève une erreur si la requête échoue)
  const geocode = async (q: string): Promise<SearchResult[]> => {
    const params = new URLSearchParams({
      q,
      format: 'jsonv2',
      limit: '5',
      'accept-language': 'fr'
    });
    if (SEARCH_COUNTRY_CODES) params.set('countrycodes', SEARCH_COUNTRY_CODES);

    const res = await fetch(`https://nominatim.openstreetmap.org/search?${params.toString()}`, {
      headers: { Accept: 'application/json' }
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return (await res.json()) as SearchResult[];
  };

  // Applique une position obtenue directement (coordonnées, lien, Plus Code)
  const applyDirectLocation = (lat: number, lng: number) => {
    stopLocating(); // Le choix manuel remplace le suivi GPS
    setGeoError('');
    setResults([]);
    // ⬇️ MODIFIÉ : Récupération de l'adresse
    fetchAddressFromCoords(lat, lng).then(addr => {
      applyLocation(lat, lng, null, addr);
    });
  };

  const handleSearch = async () => {
    const q = query.trim();
    if (q.length < 3) {
      setSearchError('Saisissez au moins 3 caractères.');
      return;
    }

    setIsSearching(true);
    setSearchError('');
    setResults([]);

    try {
      // 1. Coordonnées collées (ex : 31.6295, -7.9811)
      const coords = parseCoordinates(q);
      if (coords) {
        applyDirectLocation(coords.lat, coords.lng);
        return;
      }

      // 2. Lien Google Maps complet
      if (/^https?:\/\//i.test(q)) {
        const fromLink = parseGoogleMapsLink(q);
        if (fromLink) {
          applyDirectLocation(fromLink.lat, fromLink.lng);
        } else if (isShortMapsLink(q)) {
          setSearchError("Les liens courts (maps.app.goo.gl) ne peuvent pas être lus. Ouvrez le lien puis collez l'adresse complète de la page, ou les coordonnées.");
        } else {
          setSearchError("Aucune position trouvée dans ce lien.");
        }
        return;
      }

      // 3. Plus Code (ex : 8CGRJXW6+4H ou JXW6+4H Marrakech)
      const plus = parsePlusCodeInput(q);
      if (plus) {
        let target: LatLngLiteral | null = null;

        if (plus.code.indexOf('+') === 8) {
          // Code complet : décodage direct
          target = decodeFullPlusCode(plus.code);
        } else {
          // Code court : on a besoin d'une position de référence (la ville saisie, sinon la dernière position)
          let ref: LatLngLiteral | null = null;
          if (plus.locality) {
            const places = await geocode(plus.locality);
            if (places.length > 0) {
              ref = { lat: parseFloat(places[0].lat), lng: parseFloat(places[0].lon) };
            }
          } else {
            ref = lastLocationRef.current ?? { lat: defaultCenter[0], lng: defaultCenter[1] };
          }
          if (!ref) {
            setSearchError("Ville introuvable pour ce Plus Code. Vérifiez le nom de la ville ou utilisez le code complet.");
            return;
          }
          target = recoverShortPlusCode(plus.code, ref);
        }

        if (target) {
          applyDirectLocation(target.lat, target.lng);
        } else {
          setSearchError("Plus Code invalide.");
        }
        return;
      }

      // 4. Adresse classique
      const data = await geocode(q);
      if (data.length === 0) {
        setSearchError('Aucun résultat. Essayez avec le quartier et la ville.');
      } else {
        setResults(data);
      }
    } catch (err) {
      console.error("Erreur de recherche d'adresse:", err);
      setSearchError("La recherche d'adresse a échoué. Réessayez dans un instant.");
    } finally {
      setIsSearching(false);
    }
  };


  const handleSelectResult = (r: SearchResult) => {
    const lat = parseFloat(r.lat);
    const lng = parseFloat(r.lon);
    if (Number.isNaN(lat) || Number.isNaN(lng)) return;

    stopLocating(); // Le choix manuel remplace le suivi GPS
    setGeoError('');
    setResults([]);
    setQuery(r.display_name);
    applyLocation(lat, lng, null, r.display_name); // ⬅️ MODIFIÉ : Ajout de l'adresse
  };
  // ----------------------------------

  return (
    <div className="space-y-3">
      <div className="flex justify-between items-center">
        <p className="text-sm text-gray-500">Cliquez sur la carte ou déplacez le curseur.</p>
        <Button
          type="button"
          variant="outline"
          size="sm"
          onClick={handleGetCurrentLocation}
          disabled={isLocating}
          className="text-indigo-600 border-indigo-200 hover:bg-indigo-50"
        >
          {isLocating ? <Loader2 className="w-4 h-4 mr-2 animate-spin" /> : <LocateFixed className="w-4 h-4 mr-2" />}
          Ma position actuelle
        </Button>
      </div>

      {/* ⬇️ AJOUT : Barre de recherche d'adresse */}
      <div className="space-y-2">
        <div className="flex gap-2">
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={(e) => {
              // Empêche l'envoi du formulaire de profil quand on appuie sur Entrée
              if (e.key === 'Enter') {
                e.preventDefault();
                handleSearch();
              }
            }}
            placeholder="Adresse, Plus Code (JXW6+4H Marrakech) ou coordonnées"
            className="flex-1 text-sm bg-gray-50/50 border border-gray-200 rounded-xl p-2.5 text-gray-900 focus:bg-white focus:ring-2 focus:ring-green-500 focus:outline-none transition-all"
          />
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={handleSearch}
            disabled={isSearching}
            className="h-auto rounded-xl"
          >
            {isSearching ? <Loader2 className="w-4 h-4 animate-spin" /> : <Search className="w-4 h-4" />}
          </Button>
        </div>

        {searchError && <p className="text-xs text-red-600">{searchError}</p>}

        {results.length > 0 && (
          <ul className="border border-gray-200 rounded-xl overflow-hidden bg-white divide-y divide-gray-100 shadow-sm">
            {results.map((r) => (
              <li key={r.place_id}>
                <button
                  type="button"
                  onClick={() => handleSelectResult(r)}
                  className="w-full text-left text-xs text-gray-700 p-2.5 hover:bg-green-50 transition-colors"
                >
                  {r.display_name}
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
      {/* ---------------------------------- */}

      <div className="h-64 w-full rounded-xl overflow-hidden border border-gray-200 shadow-sm relative z-0">
        <MapContainer
          center={defaultCenter}
          zoom={13}
          scrollWheelZoom={false}
          style={{ height: '100%', width: '100%' }}
        >
          <TileLayer
            attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
            url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
          />
          <LocationMarker
            onLocationSelect={onLocationSelect}
            initialPosition={initialPosition}
            onAccuracyChange={setAccuracy}
            onManualSelect={stopLocating}
          />
        </MapContainer>
      </div>

      {/* ⬇️ AJOUT : Affichage de la précision et des erreurs */}
      {isLocating && (
        <p className="text-xs text-gray-500">Recherche de la meilleure position en cours…</p>
      )}

      {accuracy !== null && (
        <p
          className={`text-xs font-medium ${
            accuracy <= 50 ? 'text-emerald-600' : accuracy <= 200 ? 'text-amber-600' : 'text-red-600'
          }`}
        >
          Précision estimée : ±{Math.round(accuracy)} m
          {accuracy > 200 &&
            " — position approximative (Wi-Fi/IP). Utilisez la recherche d'adresse ou déplacez le curseur pour la corriger."}
        </p>
      )}

      {geoError && <p className="text-xs text-red-600">{geoError}</p>}
      {/* ---------------------------------- */}
    </div>
  );
}