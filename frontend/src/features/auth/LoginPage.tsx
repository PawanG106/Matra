import { useState, type FormEvent } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { Eye, EyeOff } from 'lucide-react';
import { useToast } from '../../components/ToastContext';
import { ApiError } from '../../lib/api-client';
import { useAuth } from './AuthContext';
import { AUTH_INPUT_CLASS, AUTH_SUBMIT_CLASS, AuthLayout } from './AuthLayout';

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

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
    <AuthLayout
      title="Sign in to Matra"
      subtitle="Fridge-to-Macros kitchen assistant"
      footerPrompt="New to Matra?"
      footerLinkText="Create an account"
      footerLinkTo="/register"
      onGoogleClick={handleGoogleSignIn}
    >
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
            className={`mt-1.5 ${AUTH_INPUT_CLASS}`}
          />
        </div>

        <div>
          <div className="flex items-center justify-between">
            <label htmlFor="login-password" className="block text-sm font-semibold text-ink-primary">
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
              className={`${AUTH_INPUT_CLASS} pr-11`}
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

        <button type="submit" disabled={isSubmitting} className={AUTH_SUBMIT_CLASS}>
          {isSubmitting ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </AuthLayout>
  );
}
