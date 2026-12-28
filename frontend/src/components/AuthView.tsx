import { useState } from 'react';
import { FileDiff, ShieldCheck, Sparkles } from 'lucide-react';
import { api } from '../api';
import { AuthResponse, Capabilities } from '../types';

interface Props {
  capabilities: Capabilities | null;
  onAuth: (auth: AuthResponse) => void;
}

export function AuthView({ capabilities, onAuth }: Props) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    setError(null);
    try {
      const resp =
        mode === 'login'
          ? await api.login(email, password)
          : await api.register(email, password, displayName);
      onAuth(resp);
    } catch (err: any) {
      setError(err.message || 'Authentication failed');
    } finally {
      setLoading(false);
    }
  }

  function fillDemo() {
    setMode('login');
    setEmail('demo@redliner.local');
    setPassword('DemoPassword123!');
    setError(null);
  }

  return (
    <div className="min-h-screen flex items-center justify-center bg-gradient-to-br from-slate-900 via-slate-800 to-indigo-950 p-6">
      <div className="w-full max-w-4xl grid md:grid-cols-2 bg-white rounded-2xl shadow-2xl overflow-hidden">
        <div className="bg-slate-900 text-white p-8 flex flex-col justify-between">
          <div>
            <div className="inline-flex items-center gap-2.5 text-indigo-300 font-semibold text-sm mb-6">
              <FileDiff className="w-5 h-5" />
              <span>Contract Redliner</span>
            </div>
            <h1 className="text-3xl font-bold leading-tight mb-4">
              Catch every sneaky renewal change before you sign.
            </h1>
            <p className="text-slate-300 text-sm leading-relaxed mb-8">
              Upload v1 and v2 of any lease, policy, SaaS DPA, or employment agreement. Exact hash matching
              filters untouched text; pgvector aligns moved clauses; deterministic rules catch changed numbers
              and legal traps.
            </p>
            <div className="space-y-3 text-sm text-slate-200">
              <div className="flex items-start gap-2.5">
                <ShieldCheck className="w-4 h-4 text-emerald-400 mt-0.5 shrink-0" />
                <span>Numeric trap detector for fees, %, and notice windows</span>
              </div>
              <div className="flex items-start gap-2.5">
                <Sparkles className="w-4 h-4 text-indigo-400 mt-0.5 shrink-0" />
                <span>Multi-provider Spring AI (Gemini, OpenAI, Ollama, or local mock)</span>
              </div>
            </div>
          </div>
          {capabilities && (
            <div className="mt-8 pt-4 border-t border-slate-700 text-xs text-slate-400">
              Active engine: <span className="text-slate-200 font-medium">{capabilities.aiProvider}</span> ·{' '}
              <span>{capabilities.chatModel}</span>
            </div>
          )}
        </div>

        <div className="p-8 flex flex-col justify-center">
          <div className="flex gap-2 mb-6 bg-slate-100 p-1 rounded-lg">
            <button
              type="button"
              onClick={() => { setMode('login'); setError(null); }}
              className={`flex-1 py-2 text-sm font-medium rounded-md transition ${
                mode === 'login' ? 'bg-white shadow text-slate-900' : 'text-slate-500 hover:text-slate-700'
              }`}
            >
              Sign in
            </button>
            <button
              type="button"
              onClick={() => { setMode('register'); setError(null); }}
              className={`flex-1 py-2 text-sm font-medium rounded-md transition ${
                mode === 'register' ? 'bg-white shadow text-slate-900' : 'text-slate-500 hover:text-slate-700'
              }`}
            >
              Create account
            </button>
          </div>

          <form onSubmit={handleSubmit} className="space-y-4">
            {mode === 'register' && (
              <div>
                <label className="block text-xs font-semibold text-slate-700 mb-1">Display name</label>
                <input
                  type="text"
                  required
                  value={displayName}
                  onChange={(e) => setDisplayName(e.target.value)}
                  placeholder="Alex Rivera"
                  className="w-full px-3.5 py-2.5 rounded-lg border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
                />
              </div>
            )}
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Email address</label>
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="you@company.com"
                className="w-full px-3.5 py-2.5 rounded-lg border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Password</label>
              <input
                type="password"
                required
                minLength={mode === 'register' ? 8 : 1}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder={mode === 'register' ? 'At least 8 characters' : '••••••••'}
                className="w-full px-3.5 py-2.5 rounded-lg border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>

            {error && (
              <div className="p-3 rounded-lg bg-red-50 border border-red-200 text-red-700 text-xs">{error}</div>
            )}

            <button
              type="submit"
              disabled={loading}
              className="w-full py-2.5 rounded-lg bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white font-semibold text-sm transition"
            >
              {loading ? 'Please wait...' : mode === 'login' ? 'Sign in' : 'Create account'}
            </button>
          </form>

          {capabilities?.demoSeedEnabled && (
            <div className="mt-6 pt-5 border-t border-slate-200">
              <button
                type="button"
                onClick={fillDemo}
                className="w-full py-2 rounded-lg border border-indigo-200 bg-indigo-50 hover:bg-indigo-100 text-indigo-700 text-xs font-semibold transition"
              >
                Use Demo Account (pre-loaded Lease &amp; SaaS DPA)
              </button>
              <p className="text-[11px] text-slate-500 text-center mt-2">
                demo@redliner.local / DemoPassword123!
              </p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
