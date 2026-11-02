import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Eye, EyeOff, LifeBuoy, Package, Scale, ShoppingBag } from 'lucide-react';
import loginFoodBg from '../../assets/login-food-bg.jpg';
import matraLockup from '../../assets/matra-lockup.svg';
import { useToast } from '../../components/ToastContext';
import { ApiError } from '../../lib/api-client';
import { useAuth } from './AuthContext';

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const FEATURE_ITEMS = [
  {
    icon: Package,
    title: 'Expiry-aware inventory',
    description: 'Track fridge, freezer and pantry by batch.',
  },
  {
    icon: Scale,
    title: 'Gram-exact meals',
    description: '3 scale-ready options for your remaining macros.',
  },
  {
    icon: LifeBuoy,
    title: 'Leftover rescue',
    description: 'Finish that last 50g of paneer, never waste it.',
  },
  {
    icon: ShoppingBag,
    title: 'Smart grocery list',
    description: 'Restock what ran out, tuned to your diet.',
  },
] as const;

function GoogleLogo() {
  return (
    <svg className="h-4 w-4 shrink-0" viewBox="0 0 24 24" aria-hidden="true">
      <path
        fill="#4285F4"
        d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-9.17z"
      />
      <path
        fill="#34A853"
        d="M12 24c3.3 0 6.08-1.09 8.1-2.96l-3.88-3.05c-1.08.73-2.46 1.16-4.22 1.16-3.24 0-5.99-2.19-6.97-5.14H1.03v3.14C3.04 21.14 7.21 24 12 24z"
      />
      <path
        fill="#FBBC05"
        d="M5.03 14.01c-.25-.73-.39-1.52-.39-2.34s.14-1.61.39-2.34V6.19H1.03C.37 7.51 0 9.01 0 11.67s.37 4.16 1.03 5.48l4-3.14z"
      />
      <path
        fill="#EA4335"
        d="M12 4.75c1.8 0 3.41.62 4.68 1.84l3.51-3.51C18.07 1.19 15.3 0 12 0 7.21 0 3.04 2.86 1.03 7.01l4 3.14c.98-2.95 3.73-5.4 6.97-5.4z"
      />
    </svg>
  );
}

export function LoginPage() {
  const { login } = useAuth();
  const { showToast } = useToast();
  const navigate = useNavigate();
  const location = useLocation();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const redirectTo =
    (location.state as { from?: { pathname?: string } } | null)?.from?.pathname ?? '/';

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorMessage(null);

    const trimmedEmail = email.trim();
    if (!EMAIL_PATTERN.test(trimmedEmail)) {
      const msg = 'Please enter a valid email address.';
      setErrorMessage(msg);
      showToast({ title: 'Check your email', description: msg, variant: 'error' });
      return;
    }

    if (!password) {
      const msg = 'Please enter your password.';
      setErrorMessage(msg);
      showToast({ title: 'Password required', description: msg, variant: 'error' });
      return;
    }

    setIsSubmitting(true);
    try {
      await login({ email: trimmedEmail, password });
      navigate(redirectTo, { replace: true });
    } catch (err) {
      let msg = 'Unable to reach the server. Please try again.';
      if (err instanceof ApiError) {
        msg =
          err.status === 401
            ? err.message || 'Invalid email or password.'
            : err.message || 'Unable to sign in. Please try again.';
      }
      setErrorMessage(msg);
      showToast({ title: 'Sign in failed', description: msg, variant: 'error' });
    } finally {
      setIsSubmitting(false);
    }
  }

  function handleGoogleSignIn() {
    showToast({
      title: 'Google sign-in coming soon',
      description: 'Please sign in with your email and password for now.',
    });
  }

  function handleForgotPassword() {
    showToast({
      title: 'Password reset',
      description: 'Self-service password reset is not yet enabled on this server.',
    });
  }

  return (
    <div className="flex min-h-screen w-full bg-canvas">
      {/* LEFT PANEL: Full-Bleed Food Photo & Feature List */}
      <aside className="relative hidden min-h-screen overflow-hidden lg:flex lg:w-1/2">
        <img
          src={loginFoodBg}
          alt="Fresh paneer, spinach, chickpeas, and bell peppers beside a digital kitchen scale"
          className="absolute inset-0 h-full w-full object-cover"
        />

        {/* Dark basil-green gradient overlay for WCAG AA contrast */}
        <div
          aria-hidden="true"
          className="absolute inset-0 bg-gradient-to-t from-[#172820]/95 via-[#172820]/55 to-[#172820]/80"
        />

        <div className="relative z-10 flex w-full flex-col justify-between p-10 xl:p-14">
          {/* Top-Left Brand Lockup */}
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-brand-primary p-1.5 shadow-sm">
              <img src={matraLockup} alt="Matra" className="h-full w-full object-contain" />
            </div>
            <span className="text-xl font-semibold tracking-tight text-ink-onBrand">Matra</span>
          </div>

          {/* Center-Bottom Editorial Headline & Feature List */}
          <div className="my-auto max-w-lg py-10">
            <h1 className="mb-3 text-4xl font-semibold leading-tight tracking-tight text-ink-onBrand lg:text-5xl">
              Cook exactly what your macros need.
            </h1>
            <p className="mb-10 text-lg font-normal text-white/80">
              Turn what&apos;s in your fridge into gram-exact meals.
            </p>

            <ul className="flex flex-col gap-6">
              {FEATURE_ITEMS.map(({ icon: Icon, title, description }) => (
                <li key={title} className="flex items-start gap-4">
                  <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border border-white/15 bg-white/15 text-ink-onBrand backdrop-blur-sm">
                    <Icon className="h-5 w-5" aria-hidden="true" />
                  </div>
                  <div>
                    <h2 className="text-base font-semibold text-ink-onBrand">{title}</h2>
                    <p className="text-sm text-white/80">{description}</p>
                  </div>
                </li>
              ))}
            </ul>
          </div>

          {/* Bottom-Right Floating Inventory Chip */}
          <div className="flex justify-end">
            <div className="flex items-center gap-3.5 rounded-xl border border-white/20 bg-white/95 p-3.5 shadow-lg backdrop-blur-sm">
              <div className="flex items-baseline gap-2">
                <span className="text-sm font-semibold text-ink-primary">Paneer</span>
                <span className="tabular-nums text-sm font-semibold text-ink-secondary">150 g</span>
              </div>
              <span className="rounded-full bg-status-soonBg px-2 py-0.5 text-xs font-semibold text-status-soonText">
                Expires tomorrow
              </span>
            </div>
          </div>
        </div>
      </aside>

      {/* RIGHT PANEL: Login Form Card */}
      <main className="flex min-h-screen w-full flex-col items-center justify-center bg-canvas px-6 py-12 lg:w-1/2">
        <div className="w-full max-w-[440px] rounded-2xl border border-border-subtle bg-surface p-8 shadow-sm">
          {/* Card Header */}
          <div className="mb-6 flex flex-col items-start gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-[12px] bg-brand-primary p-2 shadow-sm">
              <img src={matraLockup} alt="Matra" className="h-full w-full object-contain" />
            </div>
            <div>
              <h2 className="text-2xl font-semibold tracking-tight text-ink-primary">
                Sign in to Matra
              </h2>
              <p className="mt-1 text-sm text-ink-secondary">Fridge-to-Macros kitchen assistant</p>
            </div>
          </div>

          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            {errorMessage && (
              <div
                role="alert"
                className="rounded-lg border border-status-urgentBorder bg-status-urgentBg px-3.5 py-2.5 text-sm text-status-urgentText"
              >
                {errorMessage}
              </div>
            )}

            <div>
              <label htmlFor="login-email" className="block text-sm font-semibold text-ink-primary">
                Email
              </label>
              <input
                id="login-email"
                type="email"
                autoComplete="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="you@example.com"
                disabled={isSubmitting}
                className="mt-1.5 h-12 w-full rounded-lg border border-border-strong bg-surface-elevated px-3.5 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none focus:ring-2 focus:ring-brand-primary/20 disabled:cursor-not-allowed disabled:opacity-60"
              />
            </div>

            <div>
              <div className="flex items-center justify-between">
                <label
                  htmlFor="login-password"
                  className="block text-sm font-semibold text-ink-primary"
                >
                  Password
                </label>
                <button
                  type="button"
                  onClick={handleForgotPassword}
                  className="text-sm font-medium text-brand-primary hover:underline"
                >
                  Forgot password?
                </button>
              </div>
              <div className="relative mt-1.5">
                <input
                  id="login-password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="Enter your password"
                  disabled={isSubmitting}
                  className="h-12 w-full rounded-lg border border-border-strong bg-surface-elevated pl-3.5 pr-11 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none focus:ring-2 focus:ring-brand-primary/20 disabled:cursor-not-allowed disabled:opacity-60"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  className="absolute inset-y-0 right-0 flex items-center px-3.5 text-ink-muted transition-colors hover:text-ink-primary"
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>

            <button
              type="submit"
              disabled={isSubmitting}
              className="h-12 w-full rounded-lg bg-brand-primary font-semibold text-ink-onBrand shadow-sm transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-70"
            >
              {isSubmitting ? 'Signing in…' : 'Sign in'}
            </button>
          </form>

          {/* Divider */}
          <div className="my-5 flex items-center gap-3">
            <div className="h-px flex-1 bg-border-subtle" />
            <span className="text-xs font-medium text-ink-muted">or</span>
            <div className="h-px flex-1 bg-border-subtle" />
          </div>

          {/* Secondary OAuth Button */}
          <button
            type="button"
            onClick={handleGoogleSignIn}
            className="flex h-12 w-full items-center justify-center gap-2 rounded-lg border border-border-strong bg-surface text-sm font-medium text-ink-primary transition-colors hover:bg-canvas"
          >
            <GoogleLogo />
            <span>Continue with Google</span>
          </button>

          {/* Card Footer */}
          <p className="mt-6 text-center text-sm text-ink-secondary">
            New to Matra?{' '}
            <Link to="/register" className="font-semibold text-brand-primary hover:underline">
              Create an account
            </Link>
          </p>
        </div>

        {/* Under-Card Disclaimer */}
        <p className="mt-4 text-center text-xs text-ink-muted">
          Your kitchen data stays private to you.
        </p>
      </main>
    </div>
  );
}
