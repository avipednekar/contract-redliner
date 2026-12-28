import { useEffect, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  Download,
  EyeOff,
  Loader2,
  Mail,
  Search,
  ShieldAlert,
} from 'lucide-react';
import { api } from '../api';
import { Category, ChangeType, ClauseDiff, ComparisonRun, Severity } from '../types';
import { CategoryBadge, ChangeTypeBadge, SeverityBadge, StatusBadge } from './Badges';
import { PushbackModal } from './PushbackModal';

interface Props {
  runId: string;
  onBack: () => void;
}

const CATEGORIES: Category[] = [
  'PRICING',
  'AUTO_RENEWAL',
  'LIABILITY',
  'TERMINATION',
  'PRIVACY_DATA',
  'ARBITRATION',
  'SLA_SCOPE',
  'OTHER',
];

export function RedlineView({ runId, onBack }: Props) {
  const [run, setRun] = useState<ComparisonRun | null>(null);
  const [liveMessage, setLiveMessage] = useState('Connecting to live progress stream...');
  const [diffs, setDiffs] = useState<ClauseDiff[]>([]);
  const [allDiffsForEmail, setAllDiffsForEmail] = useState<ClauseDiff[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [hideCosmetic, setHideCosmetic] = useState(true);
  const [minSeverity, setMinSeverity] = useState<Severity | ''>('');
  const [category, setCategory] = useState<Category | ''>('');
  const [changeType, setChangeType] = useState<ChangeType | ''>('');
  const [search, setSearch] = useState('');
  const [showEmailModal, setShowEmailModal] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    let unsub: (() => void) | undefined;

    async function init() {
      try {
        const meta = await api.getComparison(runId);
        if (!active) return;
        setRun(meta);
        if (meta.status === 'COMPLETED' || meta.status === 'FAILED') {
          return;
        }
        unsub = api.subscribeToRun(
          runId,
          (ev) => {
            if (!active) return;
            setLiveMessage(ev.message);
            setRun((prev) =>
              prev ? { ...prev, status: ev.status, progressPct: ev.progressPct, overallRisk: ev.overallRisk || prev.overallRisk } : prev
            );
            if (ev.status === 'COMPLETED' || ev.status === 'FAILED') {
              api.getComparison(runId).then((full) => active && setRun(full));
            }
          },
          () => {
            // Polling fallback if SSE drops
            const timer = setInterval(async () => {
              if (!active) return clearInterval(timer);
              try {
                const updated = await api.getComparison(runId);
                setRun(updated);
                if (updated.status === 'COMPLETED' || updated.status === 'FAILED') {
                  clearInterval(timer);
                }
              } catch {
                clearInterval(timer);
              }
            }, 1500);
          }
        );
      } catch (err: any) {
        if (active) setError(err.message);
      }
    }
    init();
    return () => {
      active = false;
      unsub?.();
    };
  }, [runId]);

  useEffect(() => {
    if (run?.status !== 'COMPLETED') return;
    api
      .listDiffs(runId, { hideCosmetic, minSeverity, category, changeType, search })
      .then((list) => {
        setDiffs(list);
        setSelectedId((curr) => (list.some((d) => d.id === curr) ? curr : list[0]?.id ?? null));
      })
      .catch((err) => setError(err.message));
  }, [run?.status, runId, hideCosmetic, minSeverity, category, changeType, search]);

  useEffect(() => {
    if (run?.status !== 'COMPLETED') return;
    api.listDiffs(runId, { hideCosmetic: true }).then(setAllDiffsForEmail).catch(() => {});
  }, [run?.status, runId]);

  async function handleExportPdf() {
    if (!run) return;
    setExporting(true);
    try {
      const slug = run.agreementTitle.replace(/[^a-zA-Z0-9-_]/g, '_').toLowerCase();
      await api.downloadPdf(run.id, `redline-${slug}-v${run.baseVersionNumber}-to-v${run.targetVersionNumber}.pdf`);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setExporting(false);
    }
  }

  const selected = diffs.find((d) => d.id === selectedId) || null;
  const isRunning = run && run.status !== 'COMPLETED' && run.status !== 'FAILED';

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <button
          onClick={onBack}
          className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900"
        >
          <ArrowLeft className="w-4 h-4" />
          Back
        </button>

        {run?.status === 'COMPLETED' && (
          <div className="flex items-center gap-2.5">
            <button
              onClick={() => setShowEmailModal(true)}
              disabled={allDiffsForEmail.length === 0}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-indigo-200 bg-indigo-50 hover:bg-indigo-100 disabled:opacity-50 text-indigo-700 text-xs font-semibold transition"
            >
              <Mail className="w-4 h-4" />
              Pushback Email
            </button>
            <button
              onClick={handleExportPdf}
              disabled={exporting}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-slate-900 hover:bg-slate-800 disabled:opacity-50 text-white text-xs font-semibold transition"
            >
              <Download className="w-4 h-4" />
              {exporting ? 'Exporting...' : 'Export PDF'}
            </button>
          </div>
        )}
      </div>

      {error && <div className="p-3 rounded-xl bg-red-50 border border-red-200 text-red-700 text-sm">{error}</div>}

      {run && (
        <div className="bg-white rounded-2xl border border-slate-200 p-5 shadow-sm">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <div className="flex items-center gap-2.5 mb-1">
                <h1 className="text-xl font-bold text-slate-900">{run.agreementTitle}</h1>
                <span className="text-xs font-semibold px-2 py-0.5 rounded bg-slate-100 text-slate-700">
                  v{run.baseVersionNumber} → v{run.targetVersionNumber}
                </span>
                <StatusBadge status={run.status} />
                {run.overallRisk && <SeverityBadge severity={run.overallRisk} />}
              </div>
              <p className="text-sm text-slate-600">{run.summary || run.errorMessage || liveMessage}</p>
            </div>
            {run.aiProvider && (
              <div className="text-right text-xs text-slate-500">
                <div>AI: <span className="font-medium text-slate-700">{run.aiProvider} / {run.aiModel}</span></div>
                <div>Embed: <span className="font-medium text-slate-700">{run.embeddingModel}</span></div>
              </div>
            )}
          </div>

          {isRunning && (
            <div className="mt-4">
              <div className="flex items-center justify-between text-xs text-slate-600 mb-1.5">
                <span className="inline-flex items-center gap-1.5">
                  <Loader2 className="w-3.5 h-3.5 animate-spin text-indigo-600" />
                  {liveMessage}
                </span>
                <span className="font-semibold">{run.progressPct}%</span>
              </div>
              <div className="h-2 bg-slate-100 rounded-full overflow-hidden">
                <div
                  className="h-full bg-indigo-600 transition-all duration-300"
                  style={{ width: `${Math.max(5, run.progressPct)}%` }}
                />
              </div>
            </div>
          )}

          {run.stats && (
            <div className="mt-4 pt-4 border-t border-slate-100 grid grid-cols-2 sm:grid-cols-5 gap-3">
              {[
                ['Material changes', run.stats.material, 'text-slate-900'],
                ['Added', run.stats.added, 'text-emerald-700'],
                ['Removed', run.stats.removed, 'text-rose-700'],
                ['Cosmetic hidden', run.stats.cosmetic, 'text-slate-500'],
                ['Unchanged (skipped AI)', run.stats.unchanged, 'text-indigo-700'],
              ].map(([label, val, color]) => (
                <div key={String(label)} className="bg-slate-50 rounded-xl px-3.5 py-2.5">
                  <div className={`text-lg font-bold ${color}`}>{val}</div>
                  <div className="text-[11px] text-slate-500">{label}</div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {run?.status === 'COMPLETED' && (
        <>
          <div className="bg-white rounded-xl border border-slate-200 p-3 flex flex-wrap items-center gap-3">
            <div className="relative flex-1 min-w-[200px]">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search clauses, keywords, numbers..."
                className="w-full pl-9 pr-3 py-1.5 rounded-lg border border-slate-200 text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>

            <select
              value={minSeverity}
              onChange={(e) => setMinSeverity(e.target.value as Severity | '')}
              className="px-2.5 py-1.5 rounded-lg border border-slate-200 text-xs bg-white"
            >
              <option value="">All severities</option>
              <option value="CRITICAL">Critical only</option>
              <option value="HIGH">High+</option>
              <option value="MEDIUM">Medium+</option>
              <option value="LOW">Low+</option>
            </select>

            <select
              value={category}
              onChange={(e) => setCategory(e.target.value as Category | '')}
              className="px-2.5 py-1.5 rounded-lg border border-slate-200 text-xs bg-white"
            >
              <option value="">All categories</option>
              {CATEGORIES.map((c) => (
                <option key={c} value={c}>{c.replace('_', ' ')}</option>
              ))}
            </select>

            <select
              value={changeType}
              onChange={(e) => setChangeType(e.target.value as ChangeType | '')}
              className="px-2.5 py-1.5 rounded-lg border border-slate-200 text-xs bg-white"
            >
              <option value="">All types</option>
              <option value="MODIFIED">Modified</option>
              <option value="ADDED">Added</option>
              <option value="REMOVED">Removed</option>
            </select>

            <label className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-700 cursor-pointer select-none pl-1">
              <input
                type="checkbox"
                checked={hideCosmetic}
                onChange={(e) => setHideCosmetic(e.target.checked)}
                className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
              />
              <EyeOff className="w-3.5 h-3.5 text-slate-500" />
              Hide cosmetic edits
            </label>
          </div>

          <div className="grid lg:grid-cols-12 gap-5 items-start">
            {/* Ranked Risk Feed */}
            <div className="lg:col-span-4 space-y-2.5 max-h-[68vh] overflow-y-auto pr-1">
              {diffs.length === 0 ? (
                <div className="bg-white rounded-xl border border-slate-200 p-6 text-center text-sm text-slate-500">
                  No matching changes for the active filters.
                </div>
              ) : (
                diffs.map((d) => {
                  const heading = d.targetClause?.heading || d.baseClause?.heading || 'Clause';
                  const active = d.id === selectedId;
                  return (
                    <button
                      key={d.id}
                      onClick={() => setSelectedId(d.id)}
                      className={`w-full text-left p-3.5 rounded-xl border transition ${
                        active
                          ? 'bg-indigo-50/70 border-indigo-400 shadow-sm'
                          : 'bg-white border-slate-200 hover:border-slate-300'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2 mb-1.5">
                        <SeverityBadge severity={d.severity} />
                        <ChangeTypeBadge changeType={d.changeType} />
                      </div>
                      <div className="font-semibold text-sm text-slate-900 mb-1 line-clamp-1">{heading}</div>
                      <p className="text-xs text-slate-600 line-clamp-2 mb-2">{d.plainSummary}</p>
                      <div className="flex flex-wrap items-center gap-1.5">
                        <CategoryBadge category={d.category} />
                        {d.numericDeltas.length > 0 && (
                          <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[11px] font-semibold bg-amber-100 text-amber-800">
                            <AlertTriangle className="w-3 h-3" />
                            {d.numericDeltas.length} num
                          </span>
                        )}
                        {d.isCosmetic && (
                          <span className="text-[11px] text-slate-400 italic">cosmetic</span>
                        )}
                      </div>
                    </button>
                  );
                })
              )}
            </div>

            {/* Side-by-Side Grounded Redline Panel */}
            <div className="lg:col-span-8">
              {!selected ? (
                <div className="bg-white rounded-2xl border border-slate-200 p-10 text-center text-slate-500 text-sm">
                  Select a clause change from the ranked risk feed to inspect its grounded redline.
                </div>
              ) : (
                <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden">
                  <div className="p-5 border-b border-slate-200 bg-slate-50/60">
                    <div className="flex flex-wrap items-center gap-2 mb-2">
                      <SeverityBadge severity={selected.severity} />
                      <ChangeTypeBadge changeType={selected.changeType} />
                      <CategoryBadge category={selected.category} />
                      <span className="text-xs px-2 py-0.5 rounded bg-slate-200/70 text-slate-700 font-medium">
                        Favors: {selected.favors}
                      </span>
                      {selected.similarityScore != null && (
                        <span className="text-xs text-slate-500 ml-auto">
                          Semantic similarity: {(selected.similarityScore * 100).toFixed(1)}%
                        </span>
                      )}
                    </div>
                    <h2 className="text-lg font-bold text-slate-900">
                      {selected.targetClause?.heading || selected.baseClause?.heading || 'Clause'}
                    </h2>
                    <div className="mt-1.5 flex flex-wrap gap-2 text-xs text-slate-600 font-mono">
                      <span className="px-2 py-0.5 rounded bg-white border border-slate-200">
                        v{run.baseVersionNumber}: {selected.baseClause ? selected.baseClause.citation : '— (not present)'}
                      </span>
                      <span>↔</span>
                      <span className="px-2 py-0.5 rounded bg-white border border-slate-200">
                        v{run.targetVersionNumber}: {selected.targetClause ? selected.targetClause.citation : '— (removed)'}
                      </span>
                    </div>
                  </div>

                  {/* Numeric & Keyword Trap Callouts */}
                  {(selected.numericDeltas.length > 0 || selected.keywordTraps.length > 0) && (
                    <div className="px-5 py-3.5 bg-amber-50/70 border-b border-amber-200 space-y-2">
                      {selected.numericDeltas.length > 0 && (
                        <div className="flex flex-wrap items-center gap-2 text-xs">
                          <span className="inline-flex items-center gap-1 font-bold text-amber-900">
                            <AlertTriangle className="w-3.5 h-3.5" /> Numeric traps:
                          </span>
                          {selected.numericDeltas.map((nd, idx) => (
                            <span key={idx} className="px-2 py-0.5 rounded-full bg-amber-200/80 text-amber-950 font-semibold">
                              {nd.description}
                            </span>
                          ))}
                        </div>
                      )}
                      {selected.keywordTraps.length > 0 && (
                        <div className="flex flex-wrap items-center gap-2 text-xs">
                          <span className="inline-flex items-center gap-1 font-bold text-rose-900">
                            <ShieldAlert className="w-3.5 h-3.5" /> Legal keywords:
                          </span>
                          {selected.keywordTraps.map((kt, idx) => (
                            <span key={idx} className="px-2 py-0.5 rounded-full bg-rose-100 text-rose-900 font-semibold border border-rose-200">
                              {kt.keyword} ({kt.change})
                            </span>
                          ))}
                        </div>
                      )}
                    </div>
                  )}

                  {/* Inline Word-Level Redline */}
                  <div className="p-5 border-b border-slate-200">
                    <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2">
                      Word-Level Redline
                    </h3>
                    <div className="p-4 rounded-xl bg-slate-50 border border-slate-200 text-sm leading-relaxed whitespace-pre-wrap">
                      {selected.wordDiff.map((tok, i) =>
                        tok.op === 'DELETE' ? (
                          <span key={i} className="diff-del">{tok.text}</span>
                        ) : tok.op === 'INSERT' ? (
                          <span key={i} className="diff-ins">{tok.text}</span>
                        ) : (
                          <span key={i}>{tok.text}</span>
                        )
                      )}
                    </div>
                  </div>

                  {/* Side-by-Side Original Texts */}
                  <div className="grid md:grid-cols-2 divide-y md:divide-y-0 md:divide-x divide-slate-200 border-b border-slate-200">
                    <div className="p-4">
                      <div className="text-xs font-semibold text-rose-700 mb-1.5">
                        v{run.baseVersionNumber} Original ({selected.baseClause?.citation || 'absent'})
                      </div>
                      <p className="text-xs text-slate-700 leading-relaxed whitespace-pre-wrap">
                        {selected.baseClause?.rawText || 'Clause did not exist in v1.'}
                      </p>
                    </div>
                    <div className="p-4">
                      <div className="text-xs font-semibold text-emerald-700 mb-1.5">
                        v{run.targetVersionNumber} Updated ({selected.targetClause?.citation || 'removed'})
                      </div>
                      <p className="text-xs text-slate-700 leading-relaxed whitespace-pre-wrap">
                        {selected.targetClause?.rawText || 'Clause was removed in v2.'}
                      </p>
                    </div>
                  </div>

                  {/* Risk & Pushback */}
                  <div className="p-5 grid md:grid-cols-2 gap-4 bg-white">
                    <div className="p-3.5 rounded-xl bg-slate-50 border border-slate-200">
                      <div className="text-xs font-bold text-slate-700 mb-1">Why it matters</div>
                      <p className="text-xs text-slate-600 leading-relaxed">{selected.riskExplanation}</p>
                    </div>
                    <div className="p-3.5 rounded-xl bg-indigo-50/60 border border-indigo-100">
                      <div className="text-xs font-bold text-indigo-800 mb-1">Suggested pushback</div>
                      <p className="text-xs text-indigo-900 leading-relaxed">{selected.pushbackSuggestion}</p>
                    </div>
                  </div>
                </div>
              )}
            </div>
          </div>
        </>
      )}

      {showEmailModal && run && (
        <PushbackModal
          runId={run.id}
          diffs={allDiffsForEmail}
          onClose={() => setShowEmailModal(false)}
        />
      )}
    </div>
  );
}
