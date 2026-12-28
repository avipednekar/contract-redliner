export type DocType = 'LEASE' | 'INSURANCE' | 'SAAS_TOS' | 'EMPLOYMENT' | 'OTHER';
export type ExtractionStatus = 'PENDING' | 'EXTRACTED' | 'NEEDS_OCR' | 'FAILED';
export type ComparisonStatus = 'QUEUED' | 'EMBEDDING' | 'MATCHING' | 'ANALYZING' | 'COMPLETED' | 'FAILED';
export type Severity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL' | 'UNCLASSIFIED';
export type Category =
  | 'PRICING'
  | 'AUTO_RENEWAL'
  | 'LIABILITY'
  | 'TERMINATION'
  | 'PRIVACY_DATA'
  | 'ARBITRATION'
  | 'SLA_SCOPE'
  | 'OTHER';
export type ChangeType = 'MODIFIED' | 'ADDED' | 'REMOVED';
export type Favors = 'PROVIDER' | 'CUSTOMER' | 'NEUTRAL';
export type EmailTone = 'COLLABORATIVE' | 'FIRM' | 'CONCISE';

export interface User {
  id: string;
  email: string;
  displayName: string;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: User;
}

export interface Capabilities {
  aiProvider: string;
  chatModel: string;
  embeddingModel: string;
  embeddingDim: number;
  similarityThreshold: number;
  maxUploadBytes: number;
  demoSeedEnabled: boolean;
}

export interface Agreement {
  id: string;
  title: string;
  docType: DocType;
  versionCount: number;
  createdAt: string;
}

export interface DocumentVersion {
  id: string;
  agreementId: string;
  versionNumber: number;
  filename: string;
  mimeType: string;
  contentHash: string;
  fileSizeBytes: number;
  pageCount: number | null;
  extractionStatus: ExtractionStatus;
  errorMessage: string | null;
  clauseCount: number;
  duplicateOfExisting: boolean;
  createdAt: string;
}

export interface RunStats {
  totalBaseClauses: number;
  totalTargetClauses: number;
  unchanged: number;
  cosmetic: number;
  material: number;
  added: number;
  removed: number;
  byCategory: Record<string, number>;
  bySeverity: Record<string, number>;
}

export interface ComparisonRun {
  id: string;
  agreementId: string;
  agreementTitle: string;
  baseVersionId: string;
  baseVersionNumber: number;
  targetVersionId: string;
  targetVersionNumber: number;
  status: ComparisonStatus;
  progressPct: number;
  overallRisk: Severity | null;
  summary: string | null;
  errorMessage: string | null;
  aiProvider: string | null;
  aiModel: string | null;
  embeddingModel: string | null;
  stats: RunStats | null;
  createdAt: string;
  completedAt: string | null;
}

export interface ClauseRefView {
  id: string;
  orderIndex: number;
  sectionRef: string | null;
  heading: string | null;
  pageStart: number | null;
  pageEnd: number | null;
  citation: string;
  rawText: string;
}

export interface NumericDelta {
  kind: string;
  unit: string;
  from: number | null;
  to: number | null;
  fromRaw: string | null;
  toRaw: string | null;
  description: string;
}

export interface KeywordTrap {
  keyword: string;
  change: string;
  minSeverity: string;
  note: string;
}

export interface WordDiffToken {
  op: 'EQUAL' | 'INSERT' | 'DELETE';
  text: string;
}

export interface ClauseDiff {
  id: string;
  changeType: ChangeType;
  similarityScore: number | null;
  isCosmetic: boolean;
  category: Category;
  severity: Severity;
  favors: Favors;
  plainSummary: string;
  riskExplanation: string;
  pushbackSuggestion: string;
  baseClause: ClauseRefView | null;
  targetClause: ClauseRefView | null;
  numericDeltas: NumericDelta[];
  keywordTraps: KeywordTrap[];
  wordDiff: WordDiffToken[];
}

export interface ProgressEvent {
  runId: string;
  status: ComparisonStatus;
  progressPct: number;
  message: string;
  overallRisk: Severity | null;
}

export interface PushbackEmailResponse {
  email: string;
  includedClauseCount: number;
  tone: EmailTone;
}
