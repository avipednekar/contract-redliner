import {
  Agreement,
  AuthResponse,
  Capabilities,
  Category,
  ChangeType,
  ClauseDiff,
  ComparisonRun,
  DocType,
  DocumentVersion,
  EmailTone,
  ProgressEvent,
  PushbackEmailResponse,
  Severity,
  User,
} from './types';

const TOKEN_KEY = 'redliner_jwt';

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setStoredToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token);
  else localStorage.removeItem(TOKEN_KEY);
}

export class ApiError extends Error {
  status: number;
  code?: string;
  constructor(status: number, message: string, code?: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getStoredToken();
  const headers = new Headers(init.headers);
  if (token) headers.set('Authorization', `Bearer ${token}`);
  if (init.body && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }

  const res = await fetch(path, { ...init, headers });
  if (!res.ok) {
    let msg = `Request failed (${res.status})`;
    let code: string | undefined;
    try {
      const data = await res.json();
      msg = data.message || msg;
      code = data.code;
    } catch {
      // ignore non-JSON error
    }
    throw new ApiError(res.status, msg, code);
  }
  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

export const api = {
  capabilities: () => request<Capabilities>('/api/system/capabilities'),

  register: (email: string, password: string, displayName: string) =>
    request<AuthResponse>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, displayName }),
    }),

  login: (email: string, password: string) =>
    request<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    }),

  me: () => request<User>('/api/auth/me'),

  listAgreements: () => request<Agreement[]>('/api/agreements'),

  createAgreement: (title: string, docType: DocType) =>
    request<Agreement>('/api/agreements', {
      method: 'POST',
      body: JSON.stringify({ title, docType }),
    }),

  deleteAgreement: (id: string) =>
    request<void>(`/api/agreements/${id}`, { method: 'DELETE' }),

  listVersions: (agreementId: string) =>
    request<DocumentVersion[]>(`/api/agreements/${agreementId}/versions`),

  uploadVersion: (agreementId: string, file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return request<DocumentVersion>(`/api/agreements/${agreementId}/versions`, {
      method: 'POST',
      body: fd,
    });
  },

  startComparison: (baseVersionId: string, targetVersionId: string) =>
    request<ComparisonRun>('/api/comparisons', {
      method: 'POST',
      body: JSON.stringify({ baseVersionId, targetVersionId }),
    }),

  listComparisons: (agreementId?: string) =>
    request<ComparisonRun[]>(agreementId ? `/api/comparisons?agreementId=${agreementId}` : '/api/comparisons'),

  getComparison: (runId: string) => request<ComparisonRun>(`/api/comparisons/${runId}`),

  listDiffs: (
    runId: string,
    opts: {
      hideCosmetic: boolean;
      minSeverity?: Severity | '';
      category?: Category | '';
      changeType?: ChangeType | '';
      search?: string;
    }
  ) => {
    const params = new URLSearchParams();
    params.set('hideCosmetic', String(opts.hideCosmetic));
    if (opts.minSeverity) params.set('minSeverity', opts.minSeverity);
    if (opts.category) params.set('category', opts.category);
    if (opts.changeType) params.set('changeType', opts.changeType);
    if (opts.search?.trim()) params.set('search', opts.search.trim());
    return request<ClauseDiff[]>(`/api/comparisons/${runId}/diffs?${params.toString()}`);
  },

  generatePushbackEmail: (runId: string, diffIds: string[], tone: EmailTone) =>
    request<PushbackEmailResponse>(`/api/comparisons/${runId}/pushback-email`, {
      method: 'POST',
      body: JSON.stringify({ diffIds, tone }),
    }),

  async downloadPdf(runId: string, filename: string) {
    const token = getStoredToken();
    const res = await fetch(`/api/comparisons/${runId}/export/pdf`, {
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    });
    if (!res.ok) throw new ApiError(res.status, 'Failed to export PDF report');
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  },

  /**
   * Connects to the SSE progress endpoint using fetch() so the Authorization Bearer header
   * is sent securely without exposing the JWT in query strings.
   */
  subscribeToRun(
    runId: string,
    onEvent: (event: ProgressEvent) => void,
    onError: (err: unknown) => void
  ): () => void {
    const controller = new AbortController();
    const token = getStoredToken();

    (async () => {
      try {
        const res = await fetch(`/api/comparisons/${runId}/events`, {
          headers: {
            Accept: 'text/event-stream',
            ...(token ? { Authorization: `Bearer ${token}` } : {}),
          },
          signal: controller.signal,
        });
        if (!res.ok || !res.body) {
          throw new Error(`SSE stream failed (${res.status})`);
        }
        const reader = res.body.getReader();
        const decoder = new TextDecoder();
        let buffer = '';

        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          buffer += decoder.decode(value, { stream: true });

          const blocks = buffer.split('\n\n');
          buffer = blocks.pop() || '';
          for (const block of blocks) {
            const dataLines = block
              .split('\n')
              .filter((line) => line.startsWith('data:'))
              .map((line) => line.slice(5).trim());
            if (dataLines.length > 0) {
              const payload = JSON.parse(dataLines.join('\n')) as ProgressEvent;
              onEvent(payload);
            }
          }
        }
      } catch (err) {
        if (!controller.signal.aborted) onError(err);
      }
    })();

    return () => controller.abort();
  },
};
