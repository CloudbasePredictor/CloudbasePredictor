// Prints the job summary that the owner reads before approving a release (RELEASE.md, "Approve the release").
// Needs GITHUB_REF_NAME, GITHUB_SHA and SHA256SUMS, the digests of the unsigned files.

import { readReleaseFacts } from "./verify-version.mjs";

const { GITHUB_REF_NAME: tag, GITHUB_SHA: commit, SHA256SUMS: sums } = process.env;
if (!tag || !commit || !sums) throw new Error("GITHUB_REF_NAME, GITHUB_SHA and SHA256SUMS are required");
const { versionName, versionCode } = await readReleaseFacts();

console.log(`## Release to approve

- Tag: \`${tag}\`
- Commit: \`${commit}\`
- Version: ${versionName}, code ${versionCode * 10} (ABI APKs up to ${versionCode * 10 + 4})

The run wrote this summary itself. Before approving, take the commit from the header of the run and compare it
with the default branch (RELEASE.md, "Approve the release").

Unsigned files (SHA-256):

\`\`\`
${sums}
\`\`\``);
