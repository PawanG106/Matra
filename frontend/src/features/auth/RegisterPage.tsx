import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { Eye, EyeOff } from 'lucide-react';
import { useToast } from '../../components/ToastContext';
import { ApiError } from '../../lib/api-client';
import { useAuth } from './AuthContext';
import { AUTH_INPUT_CLASS, AUTH_SUBMIT_CLASS, AuthLayout } from './AuthLayout';

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const MIN_PASSWORD_LENGTH = 8;

export function RegisterPage() {
  const { register } = useAuth();
  const { showToast } = useToast();
  const navigate = useNavigate();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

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

    if (password.length < MIN_PASSWORD_LENGTH) {
      const msg = `Password must be at least ${MIN_PASSWORD_LENGTH} characters long.`;
      setErrorMessage(msg);
      showToast({ title: 'Password too short', description: msg, variant: 'error' });
      return;
    }

    setIsSubmitting(true);
    try {
      await register({ email: trimmedEmail, password });
      navigate('/', { replace: true });
    } catch (err) {
      let msg = 'Unable to reach the server. Please try again.';
      if (err instanceof ApiError) {
        msg =
          err.status === 409
            ? err.message || 'An account with this email already exists.'
            : err.message || 'Unable to create account. Please try again.';
      }
      setErrorMessage(msg);
      showToast({ title: 'Registration failed', description: msg, variant: 'error' });
    } finally {
      setIsSubmitting(false);
    }
  }

  function handleGoogleSignUp() {
    showToast({
      title: 'Google sign-in coming soon',
      description: 'Please create an account with your email and password for now.',
    });
  }

  return (
    <AuthLayout
      title="Create your Matra account"
      subtitle="Fridge-to-Macros kitchen assistant"
      footerPrompt="Already have an account?"
      footerLinkText="Sign in"
      footerLinkTo="/login"
      onGoogleClick={handleGoogleSignUp}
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
          <label htmlFor="register-email" className="block text-sm font-semibold text-ink-primary">
            Email
          </label>
          <input
            id="register-email"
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
          <label htmlFor="register-password" className="block text-sm font-semibold text-ink-primary">
            Password
          </label>
          <div className="relative mt-1.5">
            <input
              id="register-password"
              type={showPassword ? 'text' : 'password'}
              autoComplete="new-password"
              required
              minLength={MIN_PASSWORD_LENGTH}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="At least 8 characters"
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
          {isSubmitting ? 'Creating account…' : 'Create account'}
        </button>
      </form>
    </AuthLayout>
  );
}
