export class HttpError extends Error {
  constructor(
    readonly status: number,
    readonly problem: unknown,
  ) {
    super(`Request failed with status ${status}`);
    this.name = "HttpError";
  }
}

export const httpClient = async <T>(url: string, options?: RequestInit): Promise<T> => {
  const response = await fetch(url, options);

  const text = await response.text();
  const body = text ? safeJsonParse(text) : undefined;

  if (!response.ok) {
    // The backend answers errors as RFC 9457 application/problem+json.
    throw new HttpError(response.status, body);
  }

  return body as T;
};

const safeJsonParse = (text: string): unknown => {
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
};

export default httpClient;
