#!/usr/bin/env bash
# Hook "Stop" : lancé quand l'agent veut terminer sa réponse.
# Si du code a changé et que les tests échouent, on bloque l'agent (code 2) avec le résumé des erreurs.

input=$(cat)

# Déjà relancé une fois par ce hook : on laisse l'agent s'arrêter (évite une boucle infinie)
if echo "$input" | grep -Eq '"stop_hook_active"[[:space:]]*:[[:space:]]*true'; then
  exit 0
fi

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0

# Aucun changement dans le code : rien à vérifier
if [ -z "$(git status --porcelain -- src pom.xml)" ]; then
  exit 0
fi

log=$(mktemp)
if ./mvnw -q test > "$log" 2>&1; then
  rm -f "$log"
  exit 0
fi

echo "Les tests échouent : corrige-les avant de terminer (./mvnw test)." >&2
grep -E "<<< (FAILURE|ERROR)|^\[ERROR\]   |COMPILATION ERROR|\.java:\[" "$log" | head -n 30 >&2
rm -f "$log"
exit 2
