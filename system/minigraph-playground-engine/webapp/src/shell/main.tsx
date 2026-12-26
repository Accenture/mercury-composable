import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import { loadUiConfig } from './config';
import { MODULES } from '../modules';
import './index.css';

// The page asks the engine what it is before it shows anything: the mode, the application's
// name and the modules on offer decide what the shell registers.
loadUiConfig().then(config => {
  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      <App config={config} modules={MODULES} />
    </StrictMode>
  );
});
