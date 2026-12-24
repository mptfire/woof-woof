#!/usr/bin/env bash
set -euo pipefail

TAG="${1:?Usage: release-ngit-zapstore.sh vX.Y.Z}"
echo "[woof-release] Pushing signed tag $TAG to Private Gitea, ngit/GRASP, and Zapstore"

# 1. Push tag to private Gitea origin first
git push origin "$TAG"

# 2. Push to ngit/GRASP public remote (uses external signer; never store nsec in CI)
git push ngit "$TAG"

# 3. Publish NIP-82 + NIP-C1 release to Zapstore via zsp (NIP-46 bunker mode)
zsp publish --config zapstore/zapstore.yaml
