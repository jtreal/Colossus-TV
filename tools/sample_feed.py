import datetime as dt
import html
from pathlib import Path
import subprocess
base=Path(__file__).parent / 'fixture'
base.mkdir(exist_ok=True)
src='http://127.0.0.1:18973'
if not (base/'stream.m3u8').exists():
    subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','smptehdbars=size=1280x720:rate=24','-t','180','-pix_fmt','yuv420p','-an','-c:v','libx264','-preset','ultrafast','-g','96','-sc_threshold','0','-f','hls','-hls_time','4','-hls_playlist_type','vod','stream.m3u8'],cwd=base,check=True)
channels=[
 ('Northline','News','NL','2d79ed',['World Report','City Desk','The Brief','News at Night','Today in Focus']),
 ('Summit','Sport','S','008d75',['Race Day','Final Whistle','Match Centre','On the Water','Live Athletics']),
 ('Frame Cinema','Movies','FC','a34964',['Signal Point','New Beginnings','City of Glass','Cold Front','Showcase']),
 ('Voyage','Documentary','V','226897',['The Ocean Floor','Planet in Motion','Northbound','Islands of Fire','River Country']),
 ('Orbit','Documentary','O','573db6',['Sky Atlas','The Next Frontier','Gravity','Other Worlds','After Dark']),
 ('The Kitchen','Lifestyle','TK','b35e24',['Simple Suppers','Local Markets','At the Table','Night Shift','Bake School']),
 ('Indigo','Entertainment','I','4c53b3',['Weekend Edition','Backstage','Night Watch','The Late Show','West End']),
 ('Circuit','Sport','C','d64753',['Practice Session','The Paddock','Grid Walk','Qualifying','Race of the Day']),
 ('Atlantic','News','A','257996',['Business Report','Around the World','Economy Today','Tonight','Headlines']),
 ('Outpost','Documentary','OP','608c30',['Into the Forest','Frozen Country','Life in the Valley','Tides','Explore']),
 ('Studio Six','Entertainment','6','833885',['Live Lounge','Inside the Studio','Stage Door','City Sounds','After Hours']),
 ('Culture','Lifestyle','CT','30788b',['Art in Motion','The Gallery','Architecture','The Book Club','New Portraits'])]
m3u=['#EXTM3U url-tvg="'+src+'/guide.xml"']
guide=['<?xml version="1.0" encoding="utf-8"?><tv>']
programmes=[]
now=dt.datetime.now(dt.timezone.utc)
anchor=now.replace(minute=now.minute//30*30,second=0,microsecond=0)
def fmt(d): return d.strftime('%Y%m%d%H%M%S +0000')
for i,(channel,group,initials,color,titles) in enumerate(channels):
    id='sample'+str(i)
    (base/(id+'.svg')).write_text(f'<svg width="96" height="96" xmlns="http://www.w3.org/2000/svg"><rect x="4" y="4" width="88" height="88" rx="17" fill="#{color}"/><path d="M28 22 L28 74 L73 48 Z" fill="white"/><path d="M18 22 H23 V74 H18 Z" fill="#bae0ff"/></svg>')
    m3u.extend([f'#EXTINF:-1 tvg-id="{id}" tvg-chno="{i+1}" tvg-logo="{src}/{id}.svg" group-title="{group}",{channel}',f'{src}/stream.m3u8?id={id}'])
    guide.append(f'<channel id="{id}"><display-name>{channel}</display-name></channel>')
    for j in range(-32,36):
        step=dt.timedelta(minutes=[45,60,90,30,60][i%5])
        start=anchor+j*step;stop=start+step
        title=titles[j%len(titles)]
        desc='A test broadcast for checking playback and the TV guide. This local playlist shows a silent colour pattern on every channel.'
        programmes.append(f'<programme start="{fmt(start)}" stop="{fmt(stop)}" channel="{id}"><title>{title}</title><desc>{desc}</desc><category>{group}</category></programme>')
(base/'list.m3u').write_text('\n'.join(m3u)+'\n')
(base/'guide.xml').write_text('\n'.join(guide+programmes+['</tv>']))
