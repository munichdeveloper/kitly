'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { useAuth } from '@/lib/auth-context';
import { useToast } from '@/lib/toast-context';
import { ApiClient, ApiError } from '@/lib/api';
import type { TwoFactorSetupResponse } from '@/lib/api';
import Button from '@/components/Button';
import Card from '@/components/Card';
import Input from '@/components/Input';
import ProtectedRoute from '@/components/ProtectedRoute';

type Mode = 'idle' | 'setup' | 'disable' | 'regenerate';

function errorText(err: unknown, fallback: string): string {
  if (err instanceof ApiError && err.status === 429) {
    return err.retryAfterSeconds !== undefined
      ? `Zu viele Fehlversuche. Bitte warte ${err.retryAfterSeconds} Sekunden und versuche es erneut.`
      : 'Zu viele Fehlversuche. Bitte warte einen Moment und versuche es erneut.';
  }
  return (err as Error)?.message || fallback;
}

export default function AccountPage() {
  const { user, refreshUser } = useAuth();
  const { showToast } = useToast();
  const enabled = user?.twoFactorEnabled ?? false;

  const [mode, setMode] = useState<Mode>('idle');
  const [setup, setSetup] = useState<TwoFactorSetupResponse | null>(null);
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [recoveryCodes, setRecoveryCodes] = useState<string[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!setup) {
      setQrDataUrl(null);
      return;
    }
    let cancelled = false;
    import('qrcode')
      .then((QRCode) => QRCode.toDataURL(setup.otpauthUri, { margin: 1, width: 224 }))
      .then((url) => {
        if (!cancelled) setQrDataUrl(url);
      })
      .catch(() => {
        if (!cancelled) setQrDataUrl(null);
      });
    return () => {
      cancelled = true;
    };
  }, [setup]);

  const reset = () => {
    setMode('idle');
    setSetup(null);
    setCode('');
    setPassword('');
    setError('');
  };

  const run = async (action: () => Promise<void>, fallback: string) => {
    setBusy(true);
    setError('');
    try {
      await action();
    } catch (err) {
      setError(errorText(err, fallback));
    } finally {
      setBusy(false);
    }
  };

  const startSetup = () =>
    run(async () => {
      setSetup(await ApiClient.setupTwoFactor());
      setMode('setup');
    }, 'Einrichtung konnte nicht gestartet werden');

  const confirmEnable = (e: React.FormEvent) => {
    e.preventDefault();
    return run(async () => {
      const res = await ApiClient.enableTwoFactor(code.trim());
      setRecoveryCodes(res.recoveryCodes);
      reset();
      await refreshUser();
      showToast('Zwei-Faktor-Anmeldung aktiviert', 'success');
    }, 'Code ungültig');
  };

  const confirmDisable = (e: React.FormEvent) => {
    e.preventDefault();
    return run(async () => {
      await ApiClient.disableTwoFactor(password, code.trim());
      reset();
      setRecoveryCodes(null);
      await refreshUser();
      showToast('Zwei-Faktor-Anmeldung deaktiviert', 'success');
    }, 'Deaktivieren fehlgeschlagen');
  };

  const confirmRegenerate = (e: React.FormEvent) => {
    e.preventDefault();
    return run(async () => {
      const res = await ApiClient.regenerateRecoveryCodes(code.trim());
      setRecoveryCodes(res.recoveryCodes);
      reset();
    }, 'Neue Recovery-Codes konnten nicht erzeugt werden');
  };

  const copyCodes = async () => {
    if (!recoveryCodes) return;
    try {
      await navigator.clipboard.writeText(recoveryCodes.join('\n'));
      showToast('Recovery-Codes kopiert', 'success');
    } catch {
      showToast('Kopieren nicht möglich', 'error');
    }
  };

  const downloadCodes = () => {
    if (!recoveryCodes) return;
    const blob = new Blob([recoveryCodes.join('\n') + '\n'], { type: 'text/plain' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'kitly-recovery-codes.txt';
    a.click();
    URL.revokeObjectURL(url);
  };

  const codeField = (
    <Input
      label="Code aus der Authenticator-App"
      type="text"
      value={code}
      onChange={(e) => setCode(e.target.value)}
      required
      autoComplete="one-time-code"
      inputMode="numeric"
      placeholder="6-stelliger Code"
    />
  );

  const errorBox = error && (
    <div className="mb-4 p-3 bg-red-950/50 border border-red-800 text-red-400 rounded-lg text-sm" role="alert">
      {error}
    </div>
  );

  return (
    <ProtectedRoute>
      <div className="min-h-screen bg-gradient-to-br from-zinc-950 via-zinc-900 to-violet-950">
        <div className="max-w-2xl mx-auto px-4 py-8">
          <Link href="/workspaces" className="text-sm text-violet-400 hover:text-violet-300">
            ← Zurück zu den Workspaces
          </Link>
          <h1 className="text-3xl font-bold text-white mt-4 mb-6">Kontoeinstellungen</h1>

          <Card>
            <div className="flex items-center justify-between mb-4">
              <h2 className="text-xl font-semibold text-white">Zwei-Faktor-Anmeldung</h2>
              <span
                className={`px-2.5 py-0.5 rounded-full text-xs font-medium ${
                  enabled ? 'bg-green-900 text-green-200' : 'bg-zinc-800 text-zinc-300'
                }`}
              >
                {enabled ? 'Aktiv' : 'Nicht aktiv'}
              </span>
            </div>

            {recoveryCodes && (
              <div className="mb-6 p-4 border border-amber-700 bg-amber-950/30 rounded-lg">
                <p className="text-amber-300 text-sm mb-3">
                  Speichere diese Recovery-Codes an einem sicheren Ort. Sie werden nur jetzt einmalig angezeigt
                  und können jeweils einmal verwendet werden.
                </p>
                <ul className="grid grid-cols-2 gap-2 font-mono text-zinc-100 mb-4">
                  {recoveryCodes.map((c) => (
                    <li key={c} className="bg-zinc-800 rounded px-3 py-1">{c}</li>
                  ))}
                </ul>
                <div className="flex gap-2">
                  <Button variant="secondary" onClick={copyCodes}>Kopieren</Button>
                  <Button variant="secondary" onClick={downloadCodes}>Herunterladen</Button>
                  <Button onClick={() => setRecoveryCodes(null)}>Fertig</Button>
                </div>
              </div>
            )}

            {mode === 'idle' && (
              <>
                <p className="text-zinc-400 mb-4">
                  {enabled
                    ? 'Beim Anmelden wird zusätzlich ein Code aus deiner Authenticator-App abgefragt.'
                    : 'Schütze dein Konto mit einem zusätzlichen Code aus einer Authenticator-App.'}
                </p>
                {errorBox}
                {enabled ? (
                  <div className="flex gap-2">
                    <Button variant="secondary" onClick={() => { setError(''); setMode('regenerate'); }}>
                      Neue Recovery-Codes erzeugen
                    </Button>
                    <Button variant="danger" onClick={() => { setError(''); setMode('disable'); }}>
                      Deaktivieren
                    </Button>
                  </div>
                ) : (
                  <Button onClick={startSetup} disabled={busy}>2FA einrichten</Button>
                )}
              </>
            )}

            {mode === 'setup' && setup && (
              <form onSubmit={confirmEnable}>
                <p className="text-zinc-400 mb-4">
                  Scanne den QR-Code mit deiner Authenticator-App oder gib das Secret manuell ein.
                  Bestätige danach mit dem angezeigten Code.
                </p>
                {qrDataUrl && (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img src={qrDataUrl} alt="QR-Code für die Authenticator-App" width={224} height={224} className="mb-4 rounded bg-white" />
                )}
                <p className="text-sm text-zinc-400 mb-1">Secret</p>
                <p className="font-mono text-zinc-100 bg-zinc-800 rounded px-3 py-2 mb-4 break-all select-all">
                  {setup.secret}
                </p>
                {codeField}
                {errorBox}
                <div className="flex gap-2">
                  <Button type="submit" disabled={busy}>Bestätigen</Button>
                  <Button type="button" variant="secondary" onClick={reset} disabled={busy}>Abbrechen</Button>
                </div>
              </form>
            )}

            {mode === 'disable' && (
              <form onSubmit={confirmDisable}>
                <Input
                  label="Passwort"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  required
                  autoComplete="current-password"
                />
                {codeField}
                {errorBox}
                <div className="flex gap-2">
                  <Button type="submit" variant="danger" disabled={busy}>Deaktivieren</Button>
                  <Button type="button" variant="secondary" onClick={reset} disabled={busy}>Abbrechen</Button>
                </div>
              </form>
            )}

            {mode === 'regenerate' && (
              <form onSubmit={confirmRegenerate}>
                <p className="text-zinc-400 mb-4">Bisherige Recovery-Codes werden dadurch ungültig.</p>
                {codeField}
                {errorBox}
                <div className="flex gap-2">
                  <Button type="submit" disabled={busy}>Erzeugen</Button>
                  <Button type="button" variant="secondary" onClick={reset} disabled={busy}>Abbrechen</Button>
                </div>
              </form>
            )}
          </Card>
        </div>
      </div>
    </ProtectedRoute>
  );
}
