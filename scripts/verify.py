"""Offline verification of candidate artifact, privacy surface and output guards."""
import ast
import copy
import hashlib
import json
from pathlib import Path
import plistlib
import sys
import uuid
import build

ROOT = Path(__file__).resolve().parents[1]

def require(condition, message):
    if not condition:
        raise AssertionError(message)

def main():
    file = ROOT / 'profiles/hongguo-manju-scoped-dns.mobileconfig'
    raw = file.read_bytes()
    profile = plistlib.loads(raw)
    checks = []
    def check(name, function):
        try:
            function()
            checks.append({'check': name, 'status': 'PASS'})
        except Exception as exc:
            checks.append({'check': name, 'status': 'FAIL', 'error': str(exc)})

    check('Reproducible offline artifact', lambda: require(raw == build.profile_bytes(), 'Artifact differs from source'))
    def surface():
        top = {'PayloadType', 'PayloadVersion', 'PayloadIdentifier', 'PayloadUUID',
               'PayloadDisplayName', 'PayloadDescription', 'PayloadRemovalDisallowed', 'PayloadContent'}
        child_keys = {'PayloadType', 'PayloadVersion', 'PayloadIdentifier', 'PayloadUUID',
                      'PayloadDisplayName', 'DNSSettings'}
        require(set(profile) == top and profile['PayloadType'] == 'Configuration', 'Unexpected root keys')
        require(len(profile['PayloadContent']) == 1, 'Extra payload')
        child = profile['PayloadContent'][0]
        require(set(child) == child_keys and child['PayloadType'] == 'com.apple.dnsSettings.managed', 'Unexpected payload')
        dns = child['DNSSettings']
        require(set(dns) == {'DNSProtocol', 'ServerURL', 'SupplementalMatchDomains'}, 'Unexpected DNS keys')
        require(dns['DNSProtocol'] == 'HTTPS' and dns['ServerURL'] == 'https://dns.adguard-dns.com/dns-query', 'Unreviewed DNS')
        require(dns['SupplementalMatchDomains'] == sorted(build.REVIEWED), 'Broadened domain scope')
        require(profile['PayloadRemovalDisallowed'] is False, 'Not removable')
        require(profile['PayloadIdentifier'] == build.IDENTIFIER, 'Wrong namespace')
        require(len({profile['PayloadUUID'], child['PayloadUUID']}) == 2, 'Duplicate UUID')
        for value in (profile['PayloadUUID'], child['PayloadUUID']):
            uuid.UUID(value)
    check('DNS-only allowlist, removable independent namespace', surface)
    def boundaries():
        domains = profile['PayloadContent'][0]['DNSSettings']['SupplementalMatchDomains']
        def hit(host):
            return any(host == domain or host.endswith('.' + domain) for domain in domains)
        for host in ('reading.snssdk.com', 'security.snssdk.com', 'verify.zijieapi.com',
                     'v0-video-cn-private.qznovelvod.com', 'p3-reading.byteimg.com',
                     'imap.gmail.com', 'smtp.gmail.com', 'outlook.office365.com', 'apple.com'):
            require(not hit(host), 'Protected sample in scope')
        for domain in domains:
            require(hit(domain) and hit('x.' + domain), 'Scope mismatch')
            require(not hit(domain + '.example.com') and not hit('not' + domain), 'Boundary error')
    check('Protected samples and domain boundaries (model only)', boundaries)
    def paths():
        for value in ('../outside.mobileconfig', '/tmp/outside.mobileconfig', 'README.md',
                      'build/../../outside.mobileconfig', 'build/secret.txt'):
            try:
                build.checked_target(value)
            except ValueError:
                continue
            raise AssertionError('Unsafe output accepted')
    check('Reject output traversal and outside writes', paths)
    def reject_changes():
        original = build.read_rules()
        candidates = []
        for domain in ('zijieapi.com', 'snssdk.com', '*.zijieapi.com', 'byteimg.com'):
            modified = copy.deepcopy(original)
            modified['domains'][0] = domain
            candidates.append(modified)
        duplicate = copy.deepcopy(original)
        duplicate['domains'].append(duplicate['domains'][0])
        candidates.append(duplicate)
        resolver = copy.deepcopy(original)
        resolver['server_url'] = 'https://example.com/dns-query'
        candidates.append(resolver)
        for config in candidates:
            try:
                build.validate_config(config)
            except ValueError:
                continue
            raise AssertionError('Unreviewed scope or resolver accepted')
    check('Reject broad domains, wildcard, duplicate and resolver substitution', reject_changes)
    def sources():
        for source in (ROOT / 'scripts').glob('*.py'):
            ast.parse(source.read_text(encoding='utf-8'))
        for name in ('LICENSE', 'licenses/hongguo-lite-MIT.txt', 'THIRD_PARTY_NOTICES.md',
                     'docs/PRIVACY.md', 'docs/TESTING.md', 'docs/COMPATIBILITY.md'):
            require((ROOT / name).is_file(), 'Required file missing: ' + name)
        require('Copyright (c) 2026 k6nfmm7dbr-commits' in (ROOT / 'licenses/hongguo-lite-MIT.txt').read_text(), 'Upstream notice missing')
    check('Python syntax and required notices', sources)
    result = {'status': 'CANDIDATE', 'profile_sha256': hashlib.sha256(raw).hexdigest(),
              'offline_results': checks, 'phone_installation': 'PHONE_TEST_REQUIRED',
              'all_ios_versions': 'UNKNOWN', 'advertising_effect': 'UNKNOWN'}
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 1 if any(c['status'] == 'FAIL' for c in checks) else 0

if __name__ == '__main__':
    sys.exit(main())
