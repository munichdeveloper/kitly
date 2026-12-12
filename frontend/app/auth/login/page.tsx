'use client';

import { useState } from 'react';
import { useRouter } from 'next/navigation';
import Link from 'next/link';
import { ApiError } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import Button from '@/components/Button';
import Input from '@/components/Input';
import Card from '@/components/Card';

export default function LoginPage() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const router = useRouter();
  const { login, loginWithMfa } = useAuth();
  const [mfaToken, setMfaToken] = useState<string | null>(null);
  const [code, setCode] = useState('');
  const [useRecovery, setUseRecovery] = useState(false);

  const describeError = (err: unknown, fallback: string) => {
    if (err instanceof ApiError && err.status === 429) {
      const wait = err.retryAfterSeconds;
      if (wait === undefined) {
        return 'Zu viele Fehlversuche. Bitte warte einen Moment und versuche es erneut.';
      }
      const minutes = Math.ceil(wait / 60);
      return wait > 90
        ? `Zu viele Fehlversuche. Bitte warte etwa ${minutes} Minuten und versuche es erneut.`
        : `Zu viele Fehlversuche. Bitte warte ${wait} Sekunden und versuche es erneut.`;
    }
    return (err as Error)?.message || fallback;
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);

    try {
      if (mfaToken) {
        await loginWithMfa(mfaToken, code.trim());
        router.push('/workspaces');
        return;
      }
      const result = await login(email, password);
      if (result) {
        setMfaToken(result.mfaToken);
        setCode('');
        setUseRecovery(false);
        return;
      }
      router.push('/workspaces');
    } catch (err: unknown) {
      console.error('Login failed:', err);
      if (mfaToken && err instanceof ApiError && err.status === 401) {
        setError('Ungültiger Code. Bitte versuche es erneut.');
      } else {
        setError(describeError(err, 'Invalid email or password'));
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center bg-gradient-to-br from-zinc-950 via-zinc-900 to-violet-950 px-4 relative overflow-hidden">
      {/* Animated Background Elements */}
      <div className="absolute inset-0 overflow-hidden pointer-events-none">
        <div className="absolute top-1/4 left-1/4 w-96 h-96 bg-violet-600/10 rounded-full blur-3xl animate-pulse"></div>
        <div className="absolute bottom-1/4 right-1/4 w-96 h-96 bg-cyan-600/10 rounded-full blur-3xl animate-pulse" style={{ animationDelay: '1s' }}></div>
      </div>

      <Card className="w-full max-w-md shadow-2xl shadow-violet-900/20 relative z-10 animate-fade-in" variant="gradient">
        <div className="text-center mb-8">
          <div className="inline-block p-3 bg-gradient-to-br from-violet-600 to-purple-600 rounded-2xl mb-4 shadow-lg shadow-violet-600/30">
            <svg className="w-10 h-10 text-white" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13 10V3L4 14h7v7l9-11h-7z" />
            </svg>
          </div>
          <h1 className="text-4xl font-bold bg-gradient-to-r from-violet-400 via-purple-400 to-cyan-400 bg-clip-text text-transparent mb-2">
            Welcome to Kitly
          </h1>
          <p className="text-zinc-400">
            {mfaToken ? 'Zwei-Faktor-Anmeldung' : 'Sign in to your account'}
          </p>
        </div>

        <form onSubmit={handleSubmit} className="space-y-1">
          {mfaToken ? (
            <>
              <Input
                label={useRecovery ? 'Recovery-Code' : 'Code aus der Authenticator-App'}
                type="text"
                value={code}
                onChange={(e) => setCode(e.target.value)}
                required
                autoFocus
                autoComplete="one-time-code"
                inputMode={useRecovery ? 'text' : 'numeric'}
                placeholder={useRecovery ? 'Recovery-Code eingeben' : '6-stelliger Code'}
              />
              <div className="flex justify-between text-sm pb-2">
                <button
                  type="button"
                  className="text-violet-400 hover:text-violet-300 transition-colors cursor-pointer"
                  onClick={() => { setUseRecovery(!useRecovery); setCode(''); setError(''); }}
                >
                  {useRecovery ? 'Authenticator-Code verwenden' : 'Recovery-Code verwenden'}
                </button>
                <button
                  type="button"
                  className="text-zinc-400 hover:text-zinc-300 transition-colors cursor-pointer"
                  onClick={() => { setMfaToken(null); setCode(''); setPassword(''); setError(''); }}
                >
                  Abbrechen
                </button>
              </div>
            </>
          ) : (
            <>
          <Input
            label="Email"
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
            placeholder="Enter your email"
          />

          <Input
            label="Password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
            placeholder="Enter your password"
          />

            </>
          )}

          {error && (
            <div className="mb-4 p-4 bg-red-950/50 backdrop-blur-sm border border-red-800 text-red-400 rounded-lg flex items-start">
              <svg className="w-5 h-5 mr-2 mt-0.5 flex-shrink-0" fill="currentColor" viewBox="0 0 20 20">
                <path fillRule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zM8.707 7.293a1 1 0 00-1.414 1.414L8.586 10l-1.293 1.293a1 1 0 101.414 1.414L10 11.414l1.293 1.293a1 1 0 001.414-1.414L11.414 10l1.293-1.293a1 1 0 00-1.414-1.414L10 8.586 8.707 7.293z" clipRule="evenodd" />
              </svg>
              <span>{error}</span>
            </div>
          )}

          <div className="pt-2">
            <Button
              type="submit"
              disabled={loading}
              className="w-full"
            >
              {loading ? (
                <span className="flex items-center justify-center">
                  <svg className="animate-spin -ml-1 mr-3 h-5 w-5 text-white" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24">
                    <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4"></circle>
                    <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"></path>
                  </svg>
                  Signing in...
                </span>
              ) : 'Sign In'}
            </Button>
          </div>
        </form>

        <div className="mt-6 text-center">
          <p className="text-zinc-400">
            Don&apos;t have an account?{' '}
            <Link href="/auth/signup" className="text-violet-400 hover:text-violet-300 font-semibold transition-colors">
              Sign up
            </Link>
          </p>
        </div>
      </Card>
    </div>
  );
}
