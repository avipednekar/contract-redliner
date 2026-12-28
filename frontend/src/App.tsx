import { useEffect, useState } from 'react';
import { FileDiff, LogOut, Plus, ShieldCheck } from 'lucide-react';
import { api, getStoredToken, setStoredToken } from './api';
import { Agreement, AuthResponse, Capabilities, ComparisonRun, DocType, User } from './types';
import { AuthView } from './components/AuthView';
import { AgreementDetail } from './components/AgreementDetail';
import { RedlineView } from './components/RedlineView';
import { SeverityBadge, StatusBadge } from './components/Badges';

export default function App() {
  const [capabilities, setCapabilities] = useState<Capabilities | null>(null);
  const [user, setUser] = useState<User | null>(null);
  const [booting, setBooting] = useState(true);

  const [agreements, setAgreements] = useState<Agreement[]>([]);
  const [recentRuns, setRecentRuns] = useState<ComparisonRun[]>([]);
  const [selectedAgreement, setSelectedAgreement] = useState<Agreement | null>(null);
  const [activeRunId, setActiveRunId] = useState<string | null>(null);

  const [showNewModal, setShowNewModal] = useState(false);
  const [newTitle, setNewTitle] = useState('');
  const [newType, setNewType] = useState<DocType>('LEASE');

  useEffect(() => {
    Promise.all([
      api.capabilities().catch(() => null),
      getStoredToken() ? api.me().catch(() => null) : Promise.resolve(null),
    ]).then(([caps, me]) => {
      setCapabilities(caps);
      if (me) setUser(me);
      else setStoredToken(null);
      setBooting(false);
    });
  }, []);

  async function loadDashboard() {
    const [agr, runs] = await Promise.all([api.listAgreements(), api.listComparisons()]);
    setAgreements(agr);
    setRecentRuns(runs);
  }

  useEffect(() => {
    if (user) loadDashboard().catch(() => {});
  }, [user]);

  function handleAuth(resp: AuthResponse) {
    setStoredToken(resp.accessToken);
    setUser(resp.user);
  }

  function logout() {
    setStoredToken(null);
    setUser(null);
    setSelectedAgreement(null);
    setActiveRunId(null);
  }

  async function handleCreateAgreement(e: React.FormEvent) {
    e.preventDefault();
    const created = await api.createAgreement(newTitle, newType);
    setNewTitle('');
    setShowNewModal(false);
    await loadDashboard();
    setSelectedAgreement(created);
  }

  if (booting) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-50 text-slate-500 text-sm">
        Loading Contract Redliner...
      </div>
    );
  }

  if (!user) {
    return <AuthView capabilities={capabilities} onAuth={handleAuth} />;
  }

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col">
      <header className="bg-white border-b border-slate-200 sticky top-0 z-30">
        <div className="max-w-7xl mx-auto px-5 h-14 flex items-center justify-between gap-4">
          <button
            onClick={() => {
              setActiveRunId(null);
              setSelectedAgreement(null);
              loadDashboard();
            }}
            className="flex items-center gap-2 font-bold text-slate-900 text-sm"
          >
            <span className="p-1.5 rounded-lg bg-indigo-600 text-white">
              <FileDiff className="w-4 h-4" />
            </span>
            <span>Contract Redliner</span>
          </button>

          <div className="flex items-center gap-4">
            {capabilities && (
              <span className="hidden sm:inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-slate-100 text-slate-600 text-xs font-medium">
                <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
                {capabilities.aiProvider}: {capabilities.chatModel}
              </span>
            )}
            <span className="text-xs font-medium text-slate-700 hidden md:inline">{user.displayName}</span>
            <button
              onClick={logout}
              className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg hover:bg-slate-100 text-slate-600 text-xs font-medium"
            >
              <LogOut className="w-3.5 h-3.5" />
              Sign out
            </button>
          </div>
        </div>
      </header>

      <main className="flex-1 max-w-7xl w-full mx-auto px-5 py-6">
        {activeRunId ? (
          <RedlineView
            runId={activeRunId}
            onBack={() => {
              setActiveRunId(null);
              loadDashboard();
            }}
          />
        ) : selectedAgreement ? (
          <AgreementDetail
            agreement={selectedAgreement}
            onBack={() => {
              setSelectedAgreement(null);
              loadDashboard();
            }}
            onOpenRun={(id) => setActiveRunId(id)}
            onDeleted={() => {
              setSelectedAgreement(null);
              loadDashboard();
            }}
          />
        ) : (
          <div className="space-y-8">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div>
                <h1 className="text-2xl font-bold text-slate-900">Your Agreements</h1>
                <p className="text-sm text-slate-500">
                  Upload v1 and v2 of any contract or policy to uncover material changes and numeric traps.
                </p>
              </div>
              <button
                onClick={() => setShowNewModal(true)}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-semibold shadow-sm transition"
              >
                <Plus className="w-4 h-4" />
                New Agreement
              </button>
            </div>

            <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
              {agreements.length === 0 ? (
                <div className="sm:col-span-2 lg:col-span-3 bg-white rounded-2xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">
                  No agreements yet. Click <strong>New Agreement</strong> to upload your first renewal pair.
                </div>
              ) : (
                agreements.map((a) => (
                  <button
                    key={a.id}
                    onClick={() => setSelectedAgreement(a)}
                    className="text-left bg-white rounded-2xl border border-slate-200 hover:border-indigo-300 hover:shadow-md p-5 transition"
                  >
                    <div className="text-[11px] font-semibold text-indigo-600 uppercase tracking-wide mb-1.5">
                      {a.docType.replace('_', ' ')}
                    </div>
                    <h3 className="font-bold text-slate-900 mb-2">{a.title}</h3>
                    <div className="text-xs text-slate-500">{a.versionCount} version(s) uploaded</div>
                  </button>
                ))
              )}
            </div>

            <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden">
              <div className="px-5 py-4 border-b border-slate-100">
                <h2 className="font-bold text-sm text-slate-900">Recent Comparisons</h2>
              </div>
              {recentRuns.length === 0 ? (
                <div className="p-6 text-xs text-slate-500">No comparison runs yet.</div>
              ) : (
                <div className="divide-y divide-slate-100">
                  {recentRuns.map((r) => (
                    <button
                      key={r.id}
                      onClick={() => setActiveRunId(r.id)}
                      className="w-full px-5 py-3.5 flex flex-wrap items-center justify-between gap-3 text-left hover:bg-slate-50 transition"
                    >
                      <div className="min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="font-semibold text-sm text-slate-900">{r.agreementTitle}</span>
                          <span className="text-xs text-slate-500">v{r.baseVersionNumber} → v{r.targetVersionNumber}</span>
                          <StatusBadge status={r.status} />
                          {r.overallRisk && <SeverityBadge severity={r.overallRisk} />}
                        </div>
                        <p className="text-xs text-slate-500 mt-0.5 truncate">{r.summary || r.errorMessage || 'Running...'}</p>
                      </div>
                      <span className="text-xs font-semibold text-indigo-600">Inspect →</span>
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}
      </main>

      <footer className="py-4 text-center text-[11px] text-slate-400">
        Automated analysis is for informational review only and does not constitute legal advice.
      </footer>

      {showNewModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4">
          <form
            onSubmit={handleCreateAgreement}
            className="bg-white rounded-2xl shadow-xl w-full max-w-md p-6 space-y-4"
          >
            <h2 className="text-lg font-bold text-slate-900">Create Agreement</h2>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Title</label>
              <input
                type="text"
                required
                value={newTitle}
                onChange={(e) => setNewTitle(e.target.value)}
                placeholder="e.g., Apartment Lease — Oak St"
                className="w-full px-3.5 py-2 rounded-lg border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Document type</label>
              <select
                value={newType}
                onChange={(e) => setNewType(e.target.value as DocType)}
                className="w-full px-3.5 py-2 rounded-lg border border-slate-300 text-sm bg-white"
              >
                <option value="LEASE">Lease</option>
                <option value="INSURANCE">Insurance</option>
                <option value="SAAS_TOS">SaaS ToS / DPA</option>
                <option value="EMPLOYMENT">Employment</option>
                <option value="OTHER">Other</option>
              </select>
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setShowNewModal(false)}
                className="px-4 py-2 rounded-lg text-sm font-medium text-slate-600 hover:bg-slate-100"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-semibold"
              >
                Create
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
