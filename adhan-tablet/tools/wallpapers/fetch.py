import json, sys, time, urllib.parse, urllib.request, urllib.error
UA = {'User-Agent': 'BaytAdhanWallpaperBuilder/1.0 (personal, non-commercial)'}
def get(url, tries=20):
    for i in range(tries):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60).read()
        except urllib.error.HTTPError as e:
            if e.code != 429: raise
            wait = int(e.headers.get('retry-after') or 30) + 5
            print('429, waiting', wait, file=sys.stderr); time.sleep(wait)
    raise SystemExit('rate limited')
def api(**params):
    params['format'] = 'json'
    return json.loads(get('https://commons.wikimedia.org/w/api.php?' + urllib.parse.urlencode(params)))
if __name__ == '__main__':
    q, n, out = sys.argv[1], int(sys.argv[2]), sys.argv[3]
    r = api(action='query', generator='search', gsrsearch=q, gsrnamespace=6, gsrlimit=n,
            prop='imageinfo', iiprop='url|size|extmetadata', iiurlwidth=1920)
    pages = sorted(r.get('query', {}).get('pages', {}).values(), key=lambda p: p.get('index', 0))
    json.dump(pages, open(out, 'w'))
    for p in pages:
        ii = p['imageinfo'][0]; m = ii.get('extmetadata', {})
        print(p['title'][5:], ii['width'], 'x', ii['height'], '|', m.get('LicenseShortName', {}).get('value'))
