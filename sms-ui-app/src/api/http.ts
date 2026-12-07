import { InteractionRequiredAuthError } from '@azure/msal-browser';
import axios, { AxiosError, type AxiosInstance } from 'axios';
import { getMsal, hasMsal } from '../auth/msal';
import { getSelectedSchool } from '../auth/schoolStore';
import { getConfig } from '../config';

let client: AxiosInstance | undefined;

/** One axios instance. Adds the Entra access token and, for subscription admins, the chosen school. */
export function http(): AxiosInstance {
  if (client) return client;

  const instance = axios.create({ baseURL: getConfig().apiBaseUrl });
  instance.interceptors.request.use(async (request) => {
    const msal = hasMsal() ? getMsal() : undefined;
    const account = msal && (msal.getActiveAccount() ?? msal.getAllAccounts()[0]);
    const scopes = [getConfig().apiScope];
    if (msal && account) {
      try {
        const result = await msal.acquireTokenSilent({ scopes, account });
        request.headers.set('Authorization', `Bearer ${result.accessToken}`);
      } catch (error) {
        if (error instanceof InteractionRequiredAuthError) {
          await msal.acquireTokenRedirect({ scopes, account });
        }
        throw error;
      }
    }
    const school = getSelectedSchool();
    if (school && !request.headers.has('X-School-Id')) {
      request.headers.set('X-School-Id', school);
    }
    return request;
  });
  instance.interceptors.response.use(undefined, async (error: AxiosError) => {
    if (error.response?.status === 401 && hasMsal()) {
      // the token was refused (expired or revoked): sign in again
      await getMsal().loginRedirect({ scopes: [getConfig().apiScope] });
    }
    throw error;
  });

  client = instance;
  return instance;
}

export interface ApiProblem {
  message: string;
  fieldErrors: Record<string, string>;
}

/** The error body of the services (ApiError), or a generic message. */
export function toProblem(error: unknown): ApiProblem {
  if (axios.isAxiosError(error)) {
    const body = error.response?.data as { message?: string; errors?: Record<string, string> } | undefined;
    if (body?.message) {
      return { message: body.message, fieldErrors: body.errors ?? {} };
    }
    if (error.response) {
      return { message: `The server answered ${error.response.status}`, fieldErrors: {} };
    }
    return { message: 'The server could not be reached', fieldErrors: {} };
  }
  return { message: error instanceof Error ? error.message : 'Something went wrong', fieldErrors: {} };
}

export function isNotFound(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 404;
}
