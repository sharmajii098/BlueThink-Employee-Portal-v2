import {useState} from "react";
import {
  Alert,
  Button,
  Paper,
  Stack,
  Typography
} from "@mui/material";
import {api} from "../services/api";

type ModelHealth = {
  provider?: string;
  externalProcessingApproved?: boolean;
  knowledgeEnabled?: boolean;
  liveProbePerformed?: boolean;
};

export default function AiProviderHealthPanel(
  {role}: {role: string}
) {
  const [health, setHealth] =
    useState<ModelHealth | null>(null);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  if (role !== "ADMIN") return null;

  async function refresh() {
    setBusy(true);
    setError("");
    setHealth(null);

    try {
      const response = await api.get<ModelHealth>(
        "/ai/model-health",
        {timeout: 10000}
      );

      setHealth(response.data);
    } catch {
      setError("AI provider configuration could not be verified.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Paper variant="outlined" sx={{p:2}}>
      <Stack spacing={1}>
        <Typography fontWeight={700}>
          AI provider configuration
        </Typography>

        <Typography variant="body2"
          color="text.secondary">
          Administrator configuration diagnostics.
          No live external AI request is performed.
        </Typography>

        <Button variant="outlined"
          disabled={busy}
          onClick={() => void refresh()}>
          {busy ? "Checking..." : "Check configuration"}
        </Button>

        {error && <Alert severity="error">{error}</Alert>}

        {health && (
          <Stack spacing={1}>
            <Typography variant="body2">
              Inference provider: {
                health.provider || "Not reported"
              }
            </Typography>

            <Typography variant="body2">
              External processing approval: {
                health.externalProcessingApproved === true
                  ? "Approved"
                  : "Not approved or unverified"
              }
            </Typography>

            <Typography variant="body2">
              Company knowledge: {
                health.knowledgeEnabled === true
                  ? "Enabled"
                  : "Disabled or unverified"
              }
            </Typography>

            <Typography variant="body2">
              Embedding provider: Jina
            </Typography>

            <Alert severity="info">
              Configuration status does not certify
              Groq or Jina API connectivity.
            </Alert>
          </Stack>
        )}
      </Stack>
    </Paper>
  );
}