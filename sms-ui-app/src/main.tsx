import { MsalProvider } from '@azure/msal-react';
import 'bootstrap/dist/css/bootstrap.min.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import { AuthContext, AuthProvider, buildAuthState } from './auth/AuthContext';
import { devUser } from './auth/devAuth';
import { initMsal } from './auth/msal';
import { isPlaceholder, loadConfig } from './config';

const root = createRoot(document.getElementById('root')!);

function Notice({ title, text }: { title: string; text: string }) {
  return (
    <div className="container py-5">
      <div className="alert alert-warning" role="alert">
        <h1 className="h5">{title}</h1>
        <p className="mb-0">{text}</p>
      </div>
    </div>
  );
}

async function start() {
  try {
    const config = await loadConfig();
    const dev = devUser();
    if (dev) {
      root.render(
        <StrictMode>
          <AuthContext.Provider value={buildAuthState(dev)}>
            <App />
          </AuthContext.Provider>
        </StrictMode>,
      );
      return;
    }
    if (isPlaceholder(config)) {
      root.render(
        <Notice
          title="Sign-in is not configured"
          text="Edit public/config.json (clientId and authority of the sms-app registration in Entra External ID)."
        />,
      );
      return;
    }
    const msal = await initMsal(config);
    root.render(
      <StrictMode>
        <MsalProvider instance={msal}>
          <AuthProvider>
            <App />
          </AuthProvider>
        </MsalProvider>
      </StrictMode>,
    );
  } catch (error) {
    root.render(<Notice title="The application could not start" text={String(error)} />);
  }
}

void start();
