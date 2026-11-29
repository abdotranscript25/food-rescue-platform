import { Link, useLocation, useNavigate } from 'react-router-dom';
import { LogOut, ShieldCheck, UserRound } from 'lucide-react';
import { Avatar, AvatarFallback } from '@/components/ui/avatar';
import { Button } from '@/components/ui/button';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
import Logo from '@/components/brand/Logo';
import ThemeToggle from '@/components/common/ThemeToggle';
import { NAV_ITEMS } from '@/components/layout/nav';
import { useAuth } from '@/hooks/useAuth';
import { initials } from '@/lib/format';
import { roleLabel } from '@/lib/roles';

export default function Header() {
  const { firstName, lastName, email, role, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const current = NAV_ITEMS.find((item) => location.pathname === item.to || location.pathname.startsWith(`${item.to}/`));

  return (
    <header className="glass sticky top-0 z-40 border-b">
      <div className="flex h-16 items-center justify-between gap-3 px-4 md:px-8">
        <div className="flex items-center gap-3">
          <Link to="/dashboard" className="md:hidden" aria-label="Food Rescue, accueil">
            <Logo size={32} showText={false} />
          </Link>
          <p className="font-display text-lg font-semibold md:text-xl">{current?.label ?? 'Food Rescue'}</p>
        </div>

        <div className="flex items-center gap-1.5">
          <ThemeToggle />
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <Button variant="ghost" className="h-11 gap-2.5 rounded-full px-1.5 pr-3">
                <Avatar className="size-9">
                  <AvatarFallback className="bg-brand-gradient text-sm font-bold text-white">
                    {initials(firstName, lastName)}
                  </AvatarFallback>
                </Avatar>
                <div className="hidden flex-col items-start leading-tight md:flex">
                  <span className="text-sm font-semibold">
                    {firstName} {lastName}
                  </span>
                  <span className="text-xs text-muted-foreground">{roleLabel(role)}</span>
                </div>
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-60 rounded-2xl p-1.5">
              <DropdownMenuLabel>
                <div className="flex flex-col">
                  <span>
                    {firstName} {lastName}
                  </span>
                  <span className="text-xs font-normal text-muted-foreground">{email}</span>
                </div>
              </DropdownMenuLabel>
              <DropdownMenuSeparator />
              <DropdownMenuItem onClick={() => navigate('/profile')} className="rounded-lg">
                <UserRound className="mr-2 size-4" />
                Mon profil
              </DropdownMenuItem>
              <DropdownMenuItem onClick={() => navigate('/security')} className="rounded-lg">
                <ShieldCheck className="mr-2 size-4" />
                Sécurité (MFA)
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem onClick={() => void logout()} className="rounded-lg text-destructive focus:text-destructive">
                <LogOut className="mr-2 size-4" />
                Déconnexion
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </div>
    </header>
  );
}
