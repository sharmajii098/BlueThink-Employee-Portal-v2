import React from "react";
import ReactDOM from "react-dom/client";
import { Provider } from "react-redux";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter } from "react-router-dom";
import { CssBaseline } from "@mui/material";

import { store } from "./store";
import WorkspaceTheme from "./components/WorkspaceTheme";
import App from "./App";
import SessionBoundary from "./components/SessionBoundary";
import AppErrorBoundary from "./components/AppErrorBoundary";

// All portal styles live in one file, in the order the former layers loaded.
import "./styles/bluethink.css";

const queryClient = new QueryClient({ defaultOptions: { queries: {
  retry: (count, error: any) => ![401, 403, 404].includes(error?.response?.status) && count < 1,
  staleTime: 30_000,
  refetchOnWindowFocus: false,
} } });

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <Provider store={store}>
      <QueryClientProvider client={queryClient}>
        <WorkspaceTheme>
          <CssBaseline />
          <BrowserRouter>
            <AppErrorBoundary><SessionBoundary><App /></SessionBoundary></AppErrorBoundary>
          </BrowserRouter>
        </WorkspaceTheme>
      </QueryClientProvider>
    </Provider>
  </React.StrictMode>,
);
