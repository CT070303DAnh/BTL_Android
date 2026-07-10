import urllib.request
from pathlib import Path
p = Path(__file__).resolve().parent.parent / 'weights'
p.mkdir(exist_ok=True)
url = 'https://github.com/TencentARC/GFPGAN/releases/download/v1.3.0/GFPGANv1.3.pth'
dest = p / 'GFPGANv1.3.pth'
if dest.exists():
    print('Already exists', dest)
else:
    try:
        print('Downloading', url)
        urllib.request.urlretrieve(url, dest)
        print('Saved', dest)
    except Exception as e:
        print('Failed', e)
if dest.exists():
    import shutil
    shutil.copy2(dest, p / 'GFPGANv1.4.pth')
    print('Copied to', p / 'GFPGANv1.4.pth')
else:
    print('No GFPGAN file')
