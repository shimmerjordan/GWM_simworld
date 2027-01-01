#!/usr/bin/env python3
"""“上报日志”发到哪里：地址、凭证两行。加密后放进安装包（assets/tell），应用用自己的签名证书打开，见 core 里的 Tell.java。

  python tools/tell.py < 两行的文本      存成 keys/tell.bin，以后打的正式包都带上它

凭证会跟着安装包到每个人手里，加密只是不让人随手翻到，所以它只能有“往里添一份”的权限：看不到、改不了、删不掉别人的。
keys/ 不进仓库，内容也不会显示出来。没有这个文件照样能打包，那样的包里没有“发给作者”，只有“发给别人”。
"""
import hashlib
import hmac
import os
import subprocess
import sys


def mac(key, *parts):
    return hmac.new(key, b''.join(parts), hashlib.sha256).digest()


def mix(key, data):
    """和一串由 key 算出来的字节异或。加密、解密是同一步"""
    pad = b''.join(mac(key, b'1', i.to_bytes(4, 'big')) for i in range(len(data) // 32 + 1))
    return bytes(a ^ b for a, b in zip(data, pad))


def seal(secret, data, salt=None):
    """16 字节的盐，16 字节的校验，后面是内容"""
    salt = salt or os.urandom(16)
    key = mac(salt, secret)
    body = mix(key, data)
    return salt + mac(key, b'2', body)[:16] + body


def unseal(secret, box):
    """secret 不对返回 None"""
    salt, tag, body = box[:16], box[16:32], box[32:]
    key = mac(salt, secret)
    return mix(key, body) if len(box) > 32 and hmac.compare_digest(tag, mac(key, b'2', body)[:16]) else None


def cert(keytool, ks, pw):
    """签名文件里的证书"""
    p = subprocess.run([keytool, '-exportcert', '-keystore', str(ks), '-alias', 'cockpitlab', '-storepass:file', str(pw)], capture_output=True)
    if p.returncode or p.stdout[:1] != b'\x30':
        raise RuntimeError('取不出签名证书')
    return p.stdout


def main():
    import build
    if len(sys.argv) > 1 or sys.stdin.isatty():
        sys.exit(__doc__)
    l = sys.stdin.read().split()
    if len(l) != 2 or not l[0].startswith('https://'):
        sys.exit('要两行：https 开头的地址，还有凭证')
    if not (build.KEYS / 'cockpitlab.jks').is_file():
        sys.exit('这台电脑上没有签名密钥 keys/cockpitlab.jks')
    data, mine, out = '\n'.join(l).encode(), cert(build.java('keytool'), *build.keystore()), build.KEYS / 'tell.bin'
    # 内容没变就不动它，打出来的包才和上次一样
    if out.is_file() and unseal(mine, out.read_bytes()) == data:
        return print('keys/tell.bin 已经是这一份')
    out.write_bytes(seal(mine, data))
    print('存好了 keys/tell.bin。下次打包起，应用里有“发给作者”')


if __name__ == '__main__':
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    main()
