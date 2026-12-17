# Run once: creates your private signing key and stores it as GitHub secrets.
set -e
[ -f ~/reelbox-key.p12 ] && { echo "~/reelbox-key.p12 already exists"; exit 1; }
P=$(openssl rand -hex 16)
openssl req -x509 -newkey rsa:2048 -nodes -days 10000 -subj /CN=Reelsbox -keyout ~/k.pem -out ~/c.pem
openssl pkcs12 -export -inkey ~/k.pem -in ~/c.pem -name reelbox -passout pass:$P -out ~/reelbox-key.p12
rm ~/k.pem ~/c.pem
base64 ~/reelbox-key.p12 | tr -d '\n' | gh secret set KEY_B64
gh secret set KEY_PASS --body "$P"
echo "$P" > ~/reelbox-key.pass
echo "Done. Back up ~/reelbox-key.p12 and ~/reelbox-key.pass."
