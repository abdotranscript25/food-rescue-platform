import { useCallback, useEffect, useRef, useState } from 'react';
import { authApi } from '@/api/authApi';

// Délais configurables (fichier .env du frontend) :
//   VITE_IDLE_TIMEOUT_MINUTES   : inactivité avant déconnexion automatique (15 par défaut)
//   VITE_SESSION_REFRESH_MINUTES: fréquence de renouvellement de la session tant que l'utilisateur est actif (5 par défaut)
// Le serveur applique sa propre limite (jeton de 30 min, durée maximale de session de 8 h) : même si ce code était contourné,
// une session inactive finit par expirer côté serveur.
const num = (value: unknown, fallback: number) => {
  const n = Number(value);
  return Number.isFinite(n) && n > 0 ? n : fallback;
};

export const IDLE_TIMEOUT_MS = num(import.meta.env.VITE_IDLE_TIMEOUT_MINUTES, 15) * 60_000;
export const REFRESH_INTERVAL_MS = num(import.meta.env.VITE_SESSION_REFRESH_MINUTES, 5) * 60_000;
export const WARNING_MS = Math.min(60_000, IDLE_TIMEOUT_MS / 2); // l'avertissement apparaît 1 minute avant la fin
const STORAGE_KEY = 'fr:last-activity'; // partagé entre les onglets : l'activité dans un onglet protège les autres
const ACTIVITY_EVENTS = ['mousemove', 'mousedown', 'keydown', 'scroll', 'touchstart', 'click'] as const;

function readSharedActivity(): number {
  try {
    return Number(localStorage.getItem(STORAGE_KEY)) || 0;
  } catch {
    return 0;
  }
}

function writeSharedActivity(value: number) {
  try {
    localStorage.setItem(STORAGE_KEY, String(value));
  } catch {
    // stockage indisponible (navigation privée...) : le suivi reste actif pour cet onglet
  }
}

export function useIdleSession(onExpire: () => void) {
  const lastActivity = useRef(0);
  const lastRefresh = useRef(0);
  const warningRef = useRef(false);
  const expiredRef = useRef(false);
  const lastWrite = useRef(0);
  const onExpireRef = useRef(onExpire);
  const [warning, setWarning] = useState(false);
  const [secondsLeft, setSecondsLeft] = useState(Math.ceil(WARNING_MS / 1000));

  useEffect(() => {
    onExpireRef.current = onExpire;
  }, [onExpire]);

  const markActivity = useCallback(() => {
    const now = Date.now();
    lastActivity.current = now;
    if (now - lastWrite.current > 5_000) {
      lastWrite.current = now;
      writeSharedActivity(now);
    }
  }, []);

  const refreshSession = useCallback(() => {
    lastRefresh.current = Date.now();
    authApi.refresh().catch(() => {
      // 401 : l'intercepteur axios ferme la session ; autre erreur (réseau) : nouvel essai au prochain passage
    });
  }, []);

  // « Rester connecté » (bouton de l'avertissement)
  const stayConnected = useCallback(() => {
    warningRef.current = false;
    setWarning(false);
    lastActivity.current = Date.now();
    writeSharedActivity(lastActivity.current);
    refreshSession();
  }, [refreshSession]);

  useEffect(() => {
    const start = Date.now();
    lastActivity.current = start;
    lastRefresh.current = start;
    writeSharedActivity(start);

    // Pendant l'avertissement, seule une réponse explicite (bouton) prolonge la session
    const onActivity = () => {
      if (!warningRef.current) markActivity();
    };
    ACTIVITY_EVENTS.forEach((e) => window.addEventListener(e, onActivity, { passive: true }));

    const timer = window.setInterval(() => {
      if (expiredRef.current) return;
      const now = Date.now();
      const last = Math.max(lastActivity.current, readSharedActivity());
      const idle = now - last;

      if (idle >= IDLE_TIMEOUT_MS) {
        expiredRef.current = true;
        onExpireRef.current();
        return;
      }

      const shouldWarn = idle >= IDLE_TIMEOUT_MS - WARNING_MS;
      if (shouldWarn !== warningRef.current) {
        warningRef.current = shouldWarn;
        setWarning(shouldWarn);
      }
      if (shouldWarn) {
        setSecondsLeft(Math.max(0, Math.ceil((IDLE_TIMEOUT_MS - idle) / 1000)));
      } else if (now - lastRefresh.current >= REFRESH_INTERVAL_MS && last > lastRefresh.current) {
        refreshSession(); // activité depuis le dernier renouvellement : on prolonge la session
      }
    }, 1000);

    return () => {
      ACTIVITY_EVENTS.forEach((e) => window.removeEventListener(e, onActivity));
      window.clearInterval(timer);
    };
  }, [markActivity, refreshSession]);

  return { warning, secondsLeft, stayConnected };
}
