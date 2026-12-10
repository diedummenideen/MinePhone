"""Generates ports/<mc>/ Gradle projects that build the shared sources against one Minecraft version.
usage: python tools/genport.py 1.21.4 [variant ...]   (variants = extra source dirs under src/, e.g. mcef gui1216)"""
import sys, os, json, urllib.request
mc = sys.argv[1]; variants = sys.argv[2:]
def modrinth(project, game):
    r = json.load(urllib.request.urlopen(urllib.request.Request(
        f'https://api.modrinth.com/v2/project/{project}/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%22{game}%22%5D', headers={'User-Agent': 'phone-mod-dev'})))
    return r[0]['version_number'] if r else None
fapi = modrinth('fabric-api', mc)
new = mc.startswith('26')
ERAS = {'a': ('>=1.21 <=1.21.1', '1.21-1.21.1'), 'b': ('>=1.21.2 <=1.21.4', '1.21.2-1.21.4'), 'c': ('1.21.5', '1.21.5'), 'd': ('>=1.21.6 <=1.21.8', '1.21.6-1.21.8'),
        'e': ('>=1.21.9 <=1.21.10', '1.21.9-1.21.10'), 'f': ('1.21.11', '1.21.11'), 'g': ('26.1', '26.1'), 'h': ('26.3', '26.3'), 'i': ('26.2', '26.2')}
era = [v.split('/')[1] for v in variants if v.startswith('era/')][0]
rng, label = ERAS[era]
d = f'ports/{mc}'; os.makedirs(d, exist_ok=True)
open(f'{d}/gradle.properties', 'w').write(f"""org.gradle.jvmargs=-Xmx2G
minecraft_version={mc}
loader_version=0.20.1
loom_version=1.19.7
version=1.0.0
group=com.phonemod
fabric_api_version={fapi}
voicechat_api_version=2.6.0
mc_range={rng}
archives_base_name=phone-{label}
java_min={25 if new else 21}
""")
open(f'{d}/settings.gradle', 'w').write("""pluginManagement { repositories { maven { url = 'https://maven.fabricmc.net/' }; mavenCentral(); gradlePluginPortal() } }
rootProject.name = 'phone'
""")
import re, shutil, glob
def gen(srcs):
    out = f'{d}/gen'; shutil.rmtree(out, ignore_errors=True)
    for sd in srcs:
        for f in glob.glob(f'src/{sd}/java/**/*.java', recursive=True):
            t = open(f, encoding='utf8').read()
            t = re.sub(r'(?<![A-Za-z])GuiGraphics(?![A-Za-z])', 'GuiGraphicsExtractor', t)
            o = os.path.join(out, os.path.relpath(f, f'src/{sd}/java')); os.makedirs(os.path.dirname(o), exist_ok=True)
            open(o, 'w', encoding='utf8').write(t)
if new:
    gen(['main'] + [v for v in variants if v in ('phone2d', 'nomcef')])
    src = "', 'gen'"
    srcdirs = "['gen', '../../src/era/%s/java']" % era
else:
    src = ''.join(f", '../../src/{v}/java'" for v in variants)
    srcdirs = "['../../src/main/java'" + src + "]"
jar = {'1.21': '2.1.6-1.21', '1.21.1': '2.1.6-1.21.1', '1.21.2': '2.1.6-1.21.2', '1.21.3': '2.1.6-1.21.3', '1.21.4': '2.1.6-1.21.4'}.get(mc)
dep = '"maven.modrinth:mcef:%s"' % jar
NL = chr(10); TAB = chr(9)
mcef = (TAB + 'modImplementation ' + dep + NL + TAB + 'include ' + dep) if jar and 'mcef' in variants else ''
open(f'{d}/build.gradle', 'w').write(f"""plugins {{ id '{'net.fabricmc.fabric-loom' if new else 'fabric-loom'}' version "${{loom_version}}" }}
repositories {{ maven {{ url = "https://maven.maxhenkel.de/repository/public" }}
	exclusiveContent {{ forRepository {{ maven {{ url = "https://api.modrinth.com/maven" }} }}; filter {{ includeGroup "maven.modrinth" }} }} }}
sourceSets.main {{ java.srcDirs = {srcdirs}; resources.srcDirs = ['../../src/main/resources'] }}
dependencies {{
	minecraft "com.mojang:minecraft:${{project.minecraft_version}}"
	{'' if new else 'mappings loom.officialMojangMappings()'}
	{'implementation' if new else 'modImplementation'} "net.fabricmc:fabric-loader:${{project.loader_version}}"
	{'implementation' if new else 'modImplementation'} "net.fabricmc.fabric-api:fabric-api:${{project.fabric_api_version}}"
	compileOnly "de.maxhenkel.voicechat:voicechat-api:${{project.voicechat_api_version}}"
{mcef}
}}
base.archivesName = project.archives_base_name
processResources {{ filesMatching("fabric.mod.json") {{ expand "version": project.version, "mc_range": project.mc_range, "java_min": project.java_min }} }}
tasks.withType(JavaCompile).configureEach {{ it.options.release = {25 if new else 21} }}
java {{ sourceCompatibility = JavaVersion.VERSION_{25 if new else 21}; targetCompatibility = JavaVersion.VERSION_{25 if new else 21} }}
""")
print(d, fapi)
