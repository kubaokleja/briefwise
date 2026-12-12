// The only place that talks HTTP. Every request carries an X-Correlation-ID, so an error in the UI can be matched
// to the server log line (the backend echoes the ID and puts it in the MDC). Later: CSRF header and cookie auth (M4).

export const CORRELATION_HEADER = 'X-Correlation-ID';

/**
 * A failed API call. `status` 0 means the server was not reached (network error, app not running).
 * `correlationId` is shown in the UI as a reference for the logs.
 */
export class ApiError extends Error {
  readonly status: number;
  readonly title: string;
  readonly detail: string | undefined;
  readonly correlationId: string;

  constructor(status: number, title: string, detail: string | undefined, correlationId: string) {
    super(detail ? `${title}: ${detail}` : title);
    this.name = 'ApiError';
    this.status = status;
    this.title = title;
    this.detail = detail;
    this.correlationId = correlationId;
  }
}

/** RFC 9457 problem response, as produced by the backend's ApiExceptionHandler. */
interface ProblemDetail {
  title?: string;
  detail?: string;
  status?: number;
}

export function apiGet<T>(path: string, init: { signal?: AbortSignal } = {}): Promise<T> {
  return request<T>('GET', path, init.signal);
}

/** A POST without a body (e.g. "run a job now"). Returns the JSON answer. */
export function apiPost<T>(path: string, init: { signal?: AbortSignal } = {}): Promise<T> {
  return request<T>('POST', path, init.signal);
}

async function request<T>(method: 'GET' | 'POST', path: string, signal: AbortSignal | undefined): Promise<T> {
  const correlationId = crypto.randomUUID();

  let response: Response;
  try {
    response = await fetch(path, {
      method,
      headers: { Accept: 'application/json', [CORRELATION_HEADER]: correlationId },
      signal,
    });
  } catch (error) {
    // Cancelling is not a failure; let the caller see the AbortError and ignore it.
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error;
    }
    throw new ApiError(0, 'Server not reachable', 'Is the app running?', correlationId);
  }

  // The server may replace a malformed ID with its own; prefer the one it actually logged.
  const loggedId = response.headers.get(CORRELATION_HEADER) ?? correlationId;

  if (!response.ok) {
    throw await problemError(response, loggedId);
  }
  return (await response.json()) as T;
}

/**
 * POSTs a JSON body and reads the answer as Server-Sent Events (ADR 0007, 0039): `onChunk` gets the decoded text as it
 * arrives, for an SSE parser. Errors found before the stream starts (400, 429, 503) are plain problem responses and
 * throw an ApiError, like any other call; aborting via `signal` rejects with the AbortError.
 *
 * @returns the correlation ID the server logged, for errors reported inside the stream
 */
export async function apiStream(
  path: string,
  body: unknown,
  onChunk: (text: string) => void,
  signal: AbortSignal,
): Promise<string> {
  const correlationId = crypto.randomUUID();
  let response: Response;
  try {
    response = await fetch(path, {
      method: 'POST',
      headers: {
        Accept: 'text/event-stream',
        'Content-Type': 'application/json',
        [CORRELATION_HEADER]: correlationId,
      },
      body: JSON.stringify(body),
      signal,
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error;
    }
    throw new ApiError(0, 'Server not reachable', 'Is the app running?', correlationId);
  }
  const loggedId = response.headers.get(CORRELATION_HEADER) ?? correlationId;
  if (!response.ok) {
    throw await problemError(response, loggedId);
  }
  if (!response.body) {
    throw new ApiError(response.status, 'Empty response', 'The server sent no event stream.', loggedId);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder(); // UTF-8; `stream: true` keeps a character split across chunks intact
  for (;;) {
    const { done, value } = await reader.read();
    if (done) {
      const rest = decoder.decode();
      if (rest) {
        onChunk(rest);
      }
      return loggedId;
    }
    onChunk(decoder.decode(value, { stream: true }));
  }
}

async function problemError(response: Response, correlationId: string): Promise<ApiError> {
  const problem = await readProblem(response);
  return new ApiError(
    response.status,
    problem?.title ?? (response.statusText || 'Request failed'),
    problem?.detail,
    correlationId,
  );
}

async function readProblem(response: Response): Promise<ProblemDetail | undefined> {
  const contentType = response.headers.get('Content-Type') ?? '';
  if (!contentType.includes('json')) {
    return undefined;
  }
  try {
    return (await response.json()) as ProblemDetail;
  } catch {
    return undefined;
  }
}
