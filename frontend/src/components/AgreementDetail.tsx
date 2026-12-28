import { useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  CheckCircle2,
  FileText,
  GitCompareArrows,
  Trash2,
  UploadCloud,
} from 'lucide-react';
import { api } from '../api';
import { Agreement, ComparisonRun, DocumentVersion } from '../types';
import { SeverityBadge, StatusBadge } from './Badges';

interface Props {
  agreement: Agreement;
  onBack: () => void;
  onOpenRun: (runId: string) => void;
  onDeleted: () => void;
}

export function AgreementDetail({ agreement, onBack, onOpenRun, onDeleted }: Props) {
  const [versions, setVersions] = useState<DocumentVersion[]>([]);
  const [runs, setRuns] = useState<ComparisonRun[]>([]);
  const [baseId, setBaseId] = useState('');
  const [targetId, setTargetId] = useState('');
  const [uploading, setUploading] = useState(false);
  const [starting, setStarting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  async function refresh() {
    const [v, r] = await Promise.all([api.listVersions(agreement.id), api.listComparisons(agreement.id)]);
    setVersions(v);
    setRuns(r);
    const extracted = v.filter((x) => x.extractionStatus === 'EXTRACTED');
    if (extracted.length >= 2) {
      setBaseId((prev) => prev || extracted[extracted.length - 2].id);
      setTargetId((prev) => prev || extracted[extracted.length - 1].id);
    }
  }

  useEffect(() => {
    refresh().catch((e) => setError(e.message));
  }, [agreement.id]);

  async function handleFiles(fileList: FileList | null) {
    if (!fileList || fileList.length === 0) return;
    setUploading(true);
    setError(null);
    try {
      for (const file of Array.from(fileList)) {
        await api.uploadVersion(agreement.id, file);
      }
      await refresh();
    } catch (err: any) {
      setError(err.message || 'Upload failed');
    } finally {
      setUploading(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  }

  async function handleCompare() {
    if (!baseId || !targetId || baseId === targetId) return;
    setStarting(true);
    setError(null);
    try {
      const run = await api.startComparison(baseId, targetId);
      onOpenRun(run.id);
    } catch (err: any) {
      setError(err.message || 'Could not start comparison');
    } finally {
      setStarting(false);
    }
  }

  async function handleDelete() {
    if (!confirm(`Delete "${agreement.title}" and all its versions?`)) return;
    await api.deleteAgreement(agreement.id);
    onDeleted();
  }

  const readyVersions = versions.filter((v) => v.extractionStatus === 'EXTRACTED');

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <button
          onClick={onBack}
          className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900"
        >
          <ArrowLeft className="w-4 h-4" />
          All agreements
        </button>
        <button
          onClick={handleDelete}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium text-rose-600 hover:bg-rose-50"
        >
          <Trash2 className="w-3.5 h-3.5" />
          Delete agreement
        </button>
      </div>

      <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
        <div className="flex flex-wrap items-center gap-2.5 mb-4">
          <h1 className="text-2xl font-bold text-slate-900">{agreement.title}</h1>
          <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-slate-100 text-slate-600">
            {agreement.docType.replace('_', ' ')}
          </span>
        </div>

        {/* Upload Dropzone */}
        <div
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => {
            e.preventDefault();
            handleFiles(e.dataTransfer.files);
          }}
          onClick={() => fileInputRef.current?.click()}
          className="border-2 border-dashed border-slate-300 hover:border-indigo-400 bg-slate-50 hover:bg-indigo-50/40 rounded-xl p-6 text-center cursor-pointer transition"
        >
          <input
            ref={fileInputRef}
            type="file"
            multiple
            accept=".pdf,.docx,.doc,.rtf,.txt,.md"
            className="hidden"
            onChange={(e) => handleFiles(e.target.files)}
          />
          <UploadCloud className="w-8 h-8 text-indigo-500 mx-auto mb-2" />
          <p className="text-sm font-semibold text-slate-800">
            {uploading ? 'Uploading & segmenting clauses...' : 'Drop v1 / v2 files here or click to upload'}
          </p>
          <p className="text-xs text-slate-500 mt-1">PDF, DOCX, DOC, RTF, or TXT (max 20 MB per file)</p>
        </div>

        {error && <div className="mt-4 p-3 rounded-lg bg-red-50 border border-red-200 text-red-700 text-xs">{error}</div>}

        {/* Versions Table */}
        <div className="mt-6">
          <h2 className="text-sm font-bold text-slate-900 mb-3">Uploaded Versions ({versions.length})</h2>
          {versions.length === 0 ? (
            <p className="text-xs text-slate-500">No versions uploaded yet. Upload your original agreement (v1) and renewal (v2).</p>
          ) : (
            <div className="divide-y divide-slate-100 border border-slate-200 rounded-xl overflow-hidden">
              {versions.map((v) => (
                <div key={v.id} className="p-3.5 flex flex-wrap items-center justify-between gap-3 bg-white">
                  <div className="flex items-center gap-3 min-w-0">
                    <span className="px-2 py-0.5 rounded bg-slate-900 text-white text-xs font-bold">v{v.versionNumber}</span>
                    <FileText className="w-4 h-4 text-slate-400 shrink-0" />
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-slate-900 truncate">{v.filename}</div>
                      <div className="text-xs text-slate-500">
                        {v.pageCount ?? '?'} page(s) · {v.clauseCount} clause(s) · {(v.fileSizeBytes / 1024).toFixed(1)} KB
                      </div>
                      {v.errorMessage && (
                        <div className="text-xs text-rose-700 mt-1">{v.errorMessage}</div>
                      )}
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    {v.duplicateOfExisting && (
                      <span className="text-[11px] font-medium px-2 py-0.5 rounded bg-amber-100 text-amber-800">
                        Duplicate hash
                      </span>
                    )}
                    {v.extractionStatus === 'EXTRACTED' ? (
                      <span className="inline-flex items-center gap-1 text-xs font-semibold text-emerald-700">
                        <CheckCircle2 className="w-4 h-4" /> EXTRACTED
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-xs font-semibold text-rose-700">
                        <AlertCircle className="w-4 h-4" /> {v.extractionStatus}
                      </span>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Start Comparison Bar */}
        {readyVersions.length >= 2 && (
          <div className="mt-6 p-4 rounded-xl bg-indigo-50 border border-indigo-200 flex flex-wrap items-end gap-3">
            <div className="flex-1 min-w-[160px]">
              <label className="block text-xs font-semibold text-indigo-900 mb-1">Base version (old)</label>
              <select
                value={baseId}
                onChange={(e) => setBaseId(e.target.value)}
                className="w-full px-3 py-2 rounded-lg border border-indigo-200 bg-white text-sm"
              >
                {readyVersions.map((v) => (
                  <option key={v.id} value={v.id}>v{v.versionNumber} — {v.filename}</option>
                ))}
              </select>
            </div>
            <div className="flex-1 min-w-[160px]">
              <label className="block text-xs font-semibold text-indigo-900 mb-1">Target version (renewal)</label>
              <select
                value={targetId}
                onChange={(e) => setTargetId(e.target.value)}
                className="w-full px-3 py-2 rounded-lg border border-indigo-200 bg-white text-sm"
              >
                {readyVersions.map((v) => (
                  <option key={v.id} value={v.id}>v{v.versionNumber} — {v.filename}</option>
                ))}
              </select>
            </div>
            <button
              onClick={handleCompare}
              disabled={starting || !baseId || !targetId || baseId === targetId}
              className="inline-flex items-center gap-2 px-5 py-2.5 rounded-lg bg-indigo-600 hover:bg-indigo-700 disabled:opacity-50 text-white text-sm font-semibold transition"
            >
              <GitCompareArrows className="w-4 h-4" />
              {starting ? 'Starting...' : 'Run Redline'}
            </button>
          </div>
        )}
      </div>

      {/* Past Comparisons */}
      <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm">
        <h2 className="text-sm font-bold text-slate-900 mb-3">Comparison History ({runs.length})</h2>
        {runs.length === 0 ? (
          <p className="text-xs text-slate-500">No comparison runs yet.</p>
        ) : (
          <div className="divide-y divide-slate-100">
            {runs.map((r) => (
              <button
                key={r.id}
                onClick={() => onOpenRun(r.id)}
                className="w-full py-3 flex flex-wrap items-center justify-between gap-3 text-left hover:bg-slate-50 px-2 rounded-lg transition"
              >
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-semibold text-sm text-slate-900">
                      v{r.baseVersionNumber} → v{r.targetVersionNumber}
                    </span>
                    <StatusBadge status={r.status} />
                    {r.overallRisk && <SeverityBadge severity={r.overallRisk} />}
                  </div>
                  <p className="text-xs text-slate-500 mt-0.5">{r.summary || r.errorMessage || 'In progress...'}</p>
                </div>
                <span className="text-xs font-semibold text-indigo-600">Open redline →</span>
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
