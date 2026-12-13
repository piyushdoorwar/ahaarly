import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

const config = JSON.parse(readFileSync(new URL("./operational-alerts.json", import.meta.url)));
const required = (v, label) => {
  if (typeof v !== "string" || !v.trim() || /[\r\n]/.test(v) || v.startsWith("REPLACE_")) throw new Error("Required: " + label);
  return v;
};

// Render only. Nothing in this module makes a network request, changes Grafana, or sends email.
// Legacy Alerting Provisioning API group payload; use a dedicated folder and group.
export function renderGroup({ datasourceUid, folderUid, receiver, activate = false, orgID = 1 }) {
  required(datasourceUid, "datasource UID");
  required(folderUid, "folder UID");
  required(receiver, "existing email contact point name");
  if (!Number.isSafeInteger(orgID) || orgID < 1) throw new Error("Invalid org ID");
  if (typeof activate !== "boolean") throw new Error("Invalid activation flag");
  const expr = { type: "__expr__", uid: "__expr__" };
  return {
    folderUid, title: config.group, interval: config.evaluationIntervalSeconds,
    rules: config.rules.map(rule => ({
      uid: rule.uid, title: rule.title, orgID, folderUID: folderUid, ruleGroup: config.group,
      condition: "B", for: rule.pending, noDataState: rule.noDataState, execErrState: "Error",
      isPaused: !activate,
      labels: { service: "ahaarly", severity: rule.severity, requirement: rule.requirement },
      annotations: { summary: rule.summary, description: rule.runbook,
        __dashboardUid__: rule.dashboard, __panelId__: String(rule.panel) },
      notification_settings: { receiver },
      data: [
        { refId: "A", queryType: "", datasourceUid, relativeTimeRange: { from: rule.windowSeconds, to: 0 },
          model: { refId: "A", datasource: { type: "vertamedia-clickhouse-datasource", uid: datasourceUid },
            format: "table", dateTimeType: "DATETIME", dateTimeColDataType: "timestamp",
            rawQuery: true, query: rule.query, intervalMs: 60000, maxDataPoints: 1000 } },
        { refId: "B", queryType: "", datasourceUid: "__expr__", relativeTimeRange: { from: 0, to: 0 },
          model: { refId: "B", datasource: expr, type: "threshold", expression: "A",
            intervalMs: 1000, maxDataPoints: 43200, conditions: [{
              evaluator: { type: rule.operator, params: [rule.threshold] },
              operator: { type: "and" }, query: { params: ["B"] },
              reducer: { type: "last", params: [] }, type: "query"
            }] } }
      ]
    }))
  };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const args = process.argv.slice(2);
  if (args.length < 3 || args.length > 4 || (args[3] && args[3] !== "--activate")) {
    throw new Error("Usage: node render-operational-alerts.mjs <datasource-uid> <folder-uid> <existing-email-contact-point> [--activate]");
  }
  const [datasourceUid, folderUid, receiver, flag] = args;
  console.log(JSON.stringify(renderGroup({ datasourceUid, folderUid, receiver, activate: flag === "--activate" }), null, 2));
}
