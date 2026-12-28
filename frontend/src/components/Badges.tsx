import { Category, ChangeType, ComparisonStatus, Severity } from '../types';

export function SeverityBadge({ severity }: { severity: Severity | null | undefined }) {
  const s = severity || 'UNCLASSIFIED';
  const styles: Record<string, string> = {
    CRITICAL: 'bg-red-100 text-red-800 border-red-200',
    HIGH: 'bg-orange-100 text-orange-800 border-orange-200',
    MEDIUM: 'bg-amber-100 text-amber-800 border-amber-200',
    LOW: 'bg-emerald-100 text-emerald-800 border-emerald-200',
    UNCLASSIFIED: 'bg-slate-100 text-slate-700 border-slate-200',
  };
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-xs font-semibold border ${styles[s] || styles.UNCLASSIFIED}`}>
      {s}
    </span>
  );
}

export function CategoryBadge({ category }: { category: Category | null | undefined }) {
  if (!category) return null;
  const label = category.replace('_', ' ');
  return (
    <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-medium bg-indigo-50 text-indigo-700 border border-indigo-100">
      {label}
    </span>
  );
}

export function ChangeTypeBadge({ changeType }: { changeType: ChangeType }) {
  const styles: Record<ChangeType, string> = {
    MODIFIED: 'bg-blue-50 text-blue-700 border-blue-200',
    ADDED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    REMOVED: 'bg-rose-50 text-rose-700 border-rose-200',
  };
  return (
    <span className={`inline-flex items-center px-1.5 py-0.5 rounded text-[11px] font-semibold border ${styles[changeType]}`}>
      {changeType}
    </span>
  );
}

export function StatusBadge({ status }: { status: ComparisonStatus }) {
  const styles: Record<ComparisonStatus, string> = {
    QUEUED: 'bg-slate-100 text-slate-700',
    EMBEDDING: 'bg-indigo-100 text-indigo-700',
    MATCHING: 'bg-sky-100 text-sky-700',
    ANALYZING: 'bg-amber-100 text-amber-800',
    COMPLETED: 'bg-emerald-100 text-emerald-800',
    FAILED: 'bg-red-100 text-red-800',
  };
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-xs font-medium ${styles[status]}`}>
      {status}
    </span>
  );
}
