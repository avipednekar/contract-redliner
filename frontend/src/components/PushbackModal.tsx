import { useState } from 'react';
import { Check, Copy, Mail, X } from 'lucide-react';
import { api } from '../api';
import { ClauseDiff, EmailTone } from '../types';
import { SeverityBadge } from './Badges';

interface Props {
  runId: string;
  diffs: ClauseDiff[];
  onClose: () => void;
}

export function PushbackModal({ runId, diffs, onClose }: Props) {
  const defaultSelected = diffs
    .filter((d) => !d.isCosmetic && (d.severity === 'CRITICAL' || d.severity === 'HIGH'))
    .map((d) => d.id);
  const [selected, setSelected] = useState<string[]>(
    defaultSelected.length > 0 ? defaultSelected : diffs.filter((d) => !d.isCosmetic).map((d) => d.id)
  );
  const [tone, setTone] = useState<EmailTone>('COLLABORATIVE');
  const [email, setEmail] = useState('');
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function toggle(id: string) {
    setSelected((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  }

  async function generate() {
    setLoading(true);
    setError(null);
    try {
      const res = await api.generatePushbackEmail(runId, selected, tone);
      setEmail(res.email);
    } catch (err: any) {
      setError(err.message || 'Could not draft email');
    } finally {
      setLoading(false);
    }
  }

  async function copyEmail() {
    await navigator.clipboard.writeText(email);
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4">
      <div className="bg-white rounded-2xl shadow-2xl w-full max-w-3xl max-h-[90vh] flex flex-col overflow-hidden">
        <div className="px-6 py-4 border-b border-slate-200 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Mail className="w-5 h-5 text-indigo-600" />
            <h2 className="font-semibold text-slate-900">Draft Negotiation Pushback Email</h2>
          </div>
          <button onClick={onClose} className="p-1.5 rounded-lg hover:bg-slate-100 text-slate-500">
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-6 overflow-y-auto space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1.5">Email tone</label>
              <div className="inline-flex rounded-lg border border-slate-200 p-0.5 bg-slate-50">
                {(['COLLABORATIVE', 'FIRM', 'CONCISE'] as EmailTone[]).map((t) => (
                  <button
                    key={t}
                    type="button"
                    onClick={() => setTone(t)}
                    className={`px-3 py-1.5 rounded-md text-xs font-medium transition ${
                      tone === t ? 'bg-white shadow text-indigo-700' : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    {t.charAt(0) + t.slice(1).toLowerCase()}
                  </button>
                ))}
              </div>
            </div>
            <button
              type="button"
              onClick={generate}
              disabled={loading || selected.length === 0}
              className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 disabled:opacity-50 text-white text-sm font-semibold transition"
            >
              {loading ? 'Drafting...' : email ? 'Regenerate Draft' : `Draft Email (${selected.length})`}
            </button>
          </div>

          <div>
            <p className="text-xs font-semibold text-slate-700 mb-2">Clauses to include</p>
            <div className="border border-slate-200 rounded-xl divide-y divide-slate-100 max-h-44 overflow-y-auto">
              {diffs.map((d) => {
                const heading = d.targetClause?.heading || d.baseClause?.heading || 'Clause';
                return (
                  <label
                    key={d.id}
                    className="flex items-center gap-3 px-3.5 py-2.5 text-sm hover:bg-slate-50 cursor-pointer"
                  >
                    <input
                      type="checkbox"
                      checked={selected.includes(d.id)}
                      onChange={() => toggle(d.id)}
                      className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
                    />
                    <SeverityBadge severity={d.severity} />
                    <span className="truncate font-medium text-slate-800 flex-1">{heading}</span>
                    <span className="text-xs text-slate-500">{d.category.replace('_', ' ')}</span>
                  </label>
                );
              })}
            </div>
          </div>

          {error && <div className="p-3 rounded-lg bg-red-50 border border-red-200 text-red-700 text-xs">{error}</div>}

          {email && (
            <div>
              <div className="flex items-center justify-between mb-1.5">
                <label className="text-xs font-semibold text-slate-700">Editable draft</label>
                <button
                  type="button"
                  onClick={copyEmail}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md border border-slate-200 hover:bg-slate-50 text-xs font-medium text-slate-700"
                >
                  {copied ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
                  {copied ? 'Copied!' : 'Copy'}
                </button>
              </div>
              <textarea
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                rows={12}
                className="w-full p-3.5 rounded-xl border border-slate-300 text-xs font-mono leading-relaxed focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
