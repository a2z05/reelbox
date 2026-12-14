set -e
git init -b main
git add .
git commit -m "Reelbox 1.0"
gh repo create reelbox --private --source=. --push
