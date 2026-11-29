import { Toaster } from '@/components/ui/sonner';
import RouteProgress from '@/components/common/RouteProgress';
import AppRouter from '@/router/AppRouter';

export default function App() {
  return (
    <>
      <RouteProgress />
      <AppRouter />
      <Toaster position="top-right" richColors closeButton />
    </>
  );
}
