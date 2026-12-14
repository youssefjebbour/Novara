"""Renew NOVARA Gmail authorization without printing or sharing tokens."""
import base64
import hashlib
import http.server
import json
from pathlib import Path
import secrets
import time
from urllib.parse import parse_qs, urlencode, urlparse
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]

def main():
    env_path = ROOT / '.env'
    lines = env_path.read_text(encoding='utf-8').splitlines()
    env = dict(line.split('=', 1) for line in lines if line and not line.startswith('#'))
    state, verifier = secrets.token_urlsafe(32), secrets.token_urlsafe(64)
    outcome = {}

    class Callback(http.server.BaseHTTPRequestHandler):
        def log_message(self, *args): pass
        def do_GET(self):
            query = parse_qs(urlparse(self.path).query)
            if not secrets.compare_digest(query.get('state', [''])[0], state):
                self.send_error(400, 'Invalid authorization state')
                return
            outcome.update(query)
            self.send_response(200)
            self.send_header('Content-Type', 'text/plain; charset=utf-8')
            self.end_headers()
            self.wfile.write(b'NOVARA received the authorization response. You may close this tab.')

    with http.server.HTTPServer(('127.0.0.1', 0), Callback) as server:
        redirect = 'http://127.0.0.1:' + str(server.server_port) + '/'
        url = 'https://accounts.google.com/o/oauth2/v2/auth?' + urlencode({
            'client_id': env['GMAIL_CLIENT_ID'], 'redirect_uri': redirect,
            'response_type': 'code', 'access_type': 'offline', 'prompt': 'consent',
            'scope': 'https://www.googleapis.com/auth/gmail.send https://www.googleapis.com/auth/gmail.readonly',
            'state': state, 'code_challenge_method': 'S256',
            'code_challenge': base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip('='),
        })
        (ROOT / '.runtime').mkdir(exist_ok=True)
        (ROOT / '.runtime/gmail-authorization-url.txt').write_text(url, encoding='utf-8')
        print('Gmail authorization link prepared; waiting for browser consent.', flush=True)
        server.timeout = 1
        deadline = time.monotonic() + 900
        while not outcome and time.monotonic() < deadline:
            server.handle_request()
        if not outcome.get('code'):
            raise RuntimeError('Authorization not completed. Run this script again to retry.')
        body = urlencode({'grant_type': 'authorization_code', 'code': outcome['code'][0],
            'redirect_uri': redirect, 'client_id': env['GMAIL_CLIENT_ID'],
            'client_secret': env['GMAIL_CLIENT_SECRET'], 'code_verifier': verifier}).encode()
        with urlopen(Request('https://oauth2.googleapis.com/token', data=body), timeout=30) as response:
            token = json.load(response)
        if not token.get('refresh_token'):
            raise RuntimeError('Google did not issue a refresh token. Repeat authorization with consent.')
        replacement = 'GMAIL_REFRESH_TOKEN=' + token['refresh_token']
        updated = [replacement if line.startswith('GMAIL_REFRESH_TOKEN=') else line for line in lines]
        if not any(line.startswith('GMAIL_REFRESH_TOKEN=') for line in lines): updated.append(replacement)
        temporary = env_path.with_suffix('.oauth.tmp')
        temporary.write_text('\n'.join(updated) + '\n', encoding='utf-8')
        temporary.replace(env_path)
        (ROOT / '.runtime/gmail-authorization-url.txt').unlink(missing_ok=True)
        print('Gmail authorization renewed and saved to local .env. No token was printed.', flush=True)

if __name__ == '__main__':
    try: main()
    except Exception as error:
        # Provider responses and callback codes must never be logged.
        print('Gmail authorization failed (' + type(error).__name__ + '). Reopen authorization to retry.', flush=True)
        raise SystemExit(1)
