import { createTheme } from "@mui/material/styles";

export function createWorkspaceTheme(role = "EMPLOYEE") {
// Four distinct premium role identities. Security rules and routing are unchanged.
const tones: Record<string, {primary:string; tint:string; paper:string; ink:string; muted:string; line:string; highlight:string; contrast:string}> = {
  ADMIN:    {primary:"#B4233C", tint:"#FDEEF1", paper:"#F5F7FC", ink:"#101C33", muted:"#5F6F88", line:"#E3E8F1", highlight:"#E0435B", contrast:"#FFFFFF"},
  HR:       {primary:"#0F766E", tint:"#e9edf4", paper:"#F5F7FC", ink:"#101C33", muted:"#5F6F88", line:"#E3E8F1", highlight:"#14A396", contrast:"#FFFFFF"},
  MANAGER:  {primary:"#6D3FD6", tint:"#F2EDFF", paper:"#F5F7FC", ink:"#101C33", muted:"#5F6F88", line:"#E3E8F1", highlight:"#8B63F0", contrast:"#FFFFFF"},
  EMPLOYEE: {primary:"#0B4AAE", tint:"#EDF3FF", paper:"#F5F7FC", ink:"#101C33", muted:"#5F6F88", line:"#E3E8F1", highlight:"#E2231A", contrast:"#FFFFFF"},
};
const tone = tones[role.toUpperCase()] ?? tones.EMPLOYEE;
const primary = tone.primary;
return createTheme({
  palette: {
    mode: "light",
    primary: {
      main: primary,
      contrastText: "#ffffff",
    },
    secondary: {
      main: tone.highlight,
      dark: tone.primary,
      light: tone.tint,
      contrastText: tone.contrast,
    },
    success: { main: "#16875a" },
    warning: { main: "#c77816" },
    error: { main: "#c93443" },
    background: {
      default: tone.paper,
      paper: "#ffffff",
    },
    text: {
      primary: tone.ink,
      secondary: tone.muted,
    },
    divider: tone.line,
  },
  shape: {
    borderRadius: 9,
  },
  typography: {
    fontFamily:
      'Inter, "Segoe UI", Roboto, Helvetica, Arial, sans-serif',
    fontSize: 14,
    h1: { fontWeight: 600, letterSpacing: "-0.035em" },
    h2: { fontWeight: 600, letterSpacing: "-0.03em" },
    h3: { fontWeight: 600, letterSpacing: "-0.02em" },
    h4: { fontWeight: 600, letterSpacing: "-0.025em" },
    body1: { fontSize: "0.875rem", lineHeight: 1.55 },
    body2: { fontSize: "0.8125rem", lineHeight: 1.5 },
    button: { textTransform: "none", fontWeight: 600, fontSize: "0.8125rem" },
  },
  components: {
    MuiButton: {
      styleOverrides: {
        root: {
          borderRadius: 8,
          boxShadow: "none",
          minHeight: 40,
          paddingInline: 14,
        },
      },
    },
    MuiPaper: {
      styleOverrides: {
        root: {
          borderRadius: 14,
          backgroundImage: "none",
        },
      },
    },
    MuiTableCell: {
      styleOverrides: {
        head: {
          fontSize: "0.6875rem",
          fontWeight: 600,
          color: tone.ink,
          backgroundColor: tone.tint,
        },
        body: {
          fontSize: "0.78125rem",
          color: tone.ink,
        },
      },
    },
    MuiCard: {
      styleOverrides: {
        root: {
          border: `1px solid ${tone.line}`,
          boxShadow: "0 3px 14px rgba(57,43,33,.04)",
        },
      },
    },
    MuiTextField: {
      defaultProps: {
        size: "small",
      },
    },
    MuiOutlinedInput: {
      styleOverrides: {
        root: {
          borderRadius: 8,
          backgroundColor: "#ffffff",
          "&.Mui-focused": {
            backgroundColor: "#ffffff",
          },
        },
      },
    },
    MuiChip: {
      styleOverrides: {
        root: {
          fontWeight: 700,
        },
      },
    },
  },
});
}
export const theme = createWorkspaceTheme();
