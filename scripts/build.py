"""Offline, portable builder. Writes only inside this checkout; never installs."""
import argparse
import hashlib
import json
from pathlib import Path
import plistlib
import uuid

ROOT = Path(__file__).resolve().parents[1]
REVIEWED = frozenset({
    'ads3-normal.zijieapi.com', 'ads5-normal.zijieapi.com',
    'api-access.pangolin-sdk-toutiao.com',
    'api-access.pangolin-sdk-toutiao1.com',
})
NAMESPACE = uuid.UUID('15340e92-bfbd-5e1b-8a70-623a8ed7f201')
IDENTIFIER = 'local.ios-scoped-dns.hongguo-manju'
NAME = '红果漫剧定向DNS · 实验版 v0.1.0-preview'

def validate_config(config):
    domains = config['domains']
    if not isinstance(domains, list) or not all(isinstance(d, str) for d in domains):
        raise ValueError('Domains must be strings')
    if len(domains) != len(REVIEWED) or set(domains) != REVIEWED:
        raise ValueError('Domain changes require a new evidence review and release')
    if config['server_url'] != 'https://dns.adguard-dns.com/dns-query':
        raise ValueError('Unreviewed resolver')
    if config['version'] != '0.1.0-preview' or config['status'] != 'CANDIDATE':
        raise ValueError('Unsupported release status')
    if config['phone_status'] != 'PHONE_TEST_REQUIRED':
        raise ValueError('Phone acceptance must not be inferred from this builder')
    return config

def read_rules():
    return validate_config(json.loads((ROOT / 'rules.json').read_text(encoding='utf-8')))

def make_profile(config):
    return {
        'PayloadType': 'Configuration', 'PayloadVersion': 1,
        'PayloadIdentifier': IDENTIFIER,
        'PayloadUUID': str(uuid.uuid5(NAMESPACE, 'profile')).upper(),
        'PayloadDisplayName': NAME,
        'PayloadDescription': '实验性四域定向DNS配置；依赖AdGuard公共DNS，服务可见查询域名和来源IP。无根证书、无HTTPS解密。公开候选未真机验收，可能影响播放或其他App同域功能，可手动移除。',
        'PayloadRemovalDisallowed': False,
        'PayloadContent': [{
            'PayloadType': 'com.apple.dnsSettings.managed', 'PayloadVersion': 1,
            'PayloadIdentifier': IDENTIFIER + '.dns',
            'PayloadUUID': str(uuid.uuid5(NAMESPACE, 'dns')).upper(),
            'PayloadDisplayName': '四域定向加密DNS（实验候选）',
            'DNSSettings': {
                'DNSProtocol': 'HTTPS', 'ServerURL': config['server_url'],
                'SupplementalMatchDomains': sorted(config['domains']),
            },
        }],
    }

def profile_bytes():
    return plistlib.dumps(make_profile(read_rules()), fmt=plistlib.FMT_XML, sort_keys=True)

def checked_target(relative):
    candidate = Path(relative)
    if candidate.is_absolute() or '..' in candidate.parts or not candidate.parts:
        raise ValueError('Output must be a path inside this checkout')
    if candidate.parts[0] not in ('build', 'profiles') or candidate.suffix != '.mobileconfig':
        raise ValueError('Output must be a mobileconfig in build/ or profiles/')
    target = ROOT
    for part in candidate.parts:
        target = target / part
        if target.is_symlink():
            raise ValueError('Refusing symlink output path')
    if ROOT not in target.resolve().parents:
        raise ValueError('Output escapes checkout')
    return target

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', default='build/hongguo-manju-scoped-dns.mobileconfig')
    args = parser.parse_args()
    target = checked_target(args.output)
    data = profile_bytes()
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(data)
    print(json.dumps({'file': str(target.relative_to(ROOT)), 'bytes': len(data),
                      'sha256': hashlib.sha256(data).hexdigest(), 'status': 'CANDIDATE'}, ensure_ascii=False))

if __name__ == '__main__':
    main()
