# Villes

**Télécharger l'APK :** https://github.com/fgstein/cities/releases/download/latest/villes.apk
(mis à jour automatiquement à chaque push par GitHub Actions).

Application Android pour apprendre où se trouvent les villes de France.

## Principe

- Une carte satellite (orthophotos IGN, sans aucun libellé), centrée sur la France : zoom, dézoom, déplacement.
- Le nom d'une ville s'affiche en haut ; placer le réticule central dessus et valider (bouton ✓ à droite).
- La réponse est juste si le réticule est **dans la commune** (contour administratif, pas l'aire urbaine).
  Le contour de la commune s'affiche ensuite, avec la distance si c'est raté.
- Bouton « ? » : je ne sais pas (compte comme une erreur et montre la ville).
- Bouton de recentrage sur la France.
- Option (onglet Stats, activée par défaut) : les villes maîtrisées sont marquées sur la carte par un point
  discret et, à partir du zoom 8, leur contour (trait sable clair sur liseré sombre, voile léger). Aucun nom n'est affiché, et la ville demandée
  n'est jamais marquée.
- Le zoom (pincement, double tap) se fait sur le réticule.

Les villes sont proposées par ordre de population municipale (INSEE), de Paris jusqu'aux communes de
10 000 habitants (≈ 990 villes de métropole, Corse comprise).

## Fonds de carte

Bouton « calques » en bas à droite de la carte : un fond, et autant de calques qu'on veut par-dessus. Le choix est
mémorisé, séparément pour chaque fond. Aucun nom de lieu n'est affiché.

| Fond | Calques cochés par défaut |
|---|---|
| Satellite : orthophotos IGN | ombres du relief |
| Couleurs d'altitude, mer, lacs, frontières | ombres du relief, cours d'eau, villes |

| Calque | Contenu |
|---|---|
| Ombres du relief | ombrage calculé depuis un modèle d'altitude, renforcé de près pour les petites vallées |
| Courbes de niveau | en rouge, de plus en plus serrées en zoomant ; courbes IGN à partir du zoom 10,3 |
| Cours d'eau | grands cours d'eau, puis hydrographie IGN de près |
| Villes (points) | communes de plus de 10 000 habitants, les plus grandes d'abord |

![Menu](docs/screenshots/17_menu_calques.jpg) ![Altitudes](docs/screenshots/16_carte_relief.jpg)

![Vallée de Chevreuse](docs/screenshots/fonds_chevreuse.jpg)
![Alpes](docs/screenshots/fonds_alpes.jpg)

Les calques sont décrits dans [`data/style.json`](data/style.json).

## Mode agglomérations

Onglet Stats, sélecteur de mode. En mode agglomérations, chaque question porte sur une
**unité urbaine** INSEE 2020 (agglomération au sens du bâti continu, géographie 2026) : toutes ses communes
comptent comme la même ville (Versailles est dans l'agglomération de Paris, Villeurbanne dans celle de Lyon).
504 agglomérations de métropole d'au moins 10 000 habitants, classées par population totale ; l'agglomération
de Chartres est n° 65 et sert d'objectif par défaut.

![Agglomération](docs/screenshots/7_agglo_reponse.jpg) ![Stats agglomérations](docs/screenshots/8_agglo_stats.jpg)

## Mode géographie physique

452 éléments de métropole (et ceux qui touchent la frontière : Ardenne, Flandre, Léman…), inspirés des cartes murales
Vidal-Lablache : régions naturelles, massifs et plateaux, régions historiques, cours d'eau, sommets et cols, forêts,
littoral et lacs. Le type est affiché au-dessus du nom ; les départements (et l'altitude) apparaissent après la réponse.

| Élément | Réponse juste |
|---|---|
| Région, massif | dans le contour ou à moins de 5 km |
| Forêt, lac, île, baie | dans le contour ou à moins de 2 km |
| Cours d'eau | à moins de 5 km du point le plus proche du tracé |
| Sommet, col, cap | à moins de 5 km (cercle) |

Les contours sont indicatifs ; ceux en **pointillé** sont approximatifs (provinces approchées par les départements
ou les arrondissements, massifs tracés à la main). Les éléments vont des grands noms (niveau 1) aux plus petits
(niveau 3), en alternant les catégories ; l'objectif est un niveau. Chaque catégorie peut être décochée dans Stats.

La liste est dans [`tools/geo_elements.py`](tools/geo_elements.py) : ajouter une ligne suffit, puis régénérer
`data/geo.json` (voir « Données »).

![Cours d'eau](docs/screenshots/10_geo_cours_d_eau.jpg) ![Région historique](docs/screenshots/11_geo_region_historique.jpg) ![Sommet](docs/screenshots/12_geo_sommet.jpg)

## Mode mélange

Pioche dans plusieurs modes, à cocher dans Stats (par défaut : agglomérations et géographie physique). Les nouveautés
alternent entre les sources. Le mélange n'a pas de progression à lui : une réponse compte dans le mode d'origine de
l'élément, et l'objectif affiché réunit ceux des sources cochées.

![Mélange](docs/screenshots/14_melange_stats.jpg) ![Question](docs/screenshots/15_melange_question.jpg)

## Progression par mode

Chaque mode (sauf le mélange) a sa propre progression (villes maîtrisées, révisions, statistiques du jour, objectif) ; changer de
mode ne perd rien, et « Réinitialiser » n'efface que le mode affiché. Données : `data/agglos.json`, généré par
[`tools/build_agglos.py`](tools/build_agglos.py) à partir du fichier INSEE `UU2020_au_01-01-2026.zip`.

## Apprentissage

Répétition espacée au jour près (`app/src/main/java/com/cities/learn/Scheduler.kt`) :

| Situation | Effet |
|---|---|
| Trouvée du premier coup | maîtrisée, revue dans 7 jours |
| Ratée | « à réviser », reproposée **dès le lendemain** (jamais le jour même) |
| Retrouvée après une erreur | « en cours », revue dans 3 jours, puis ×2,5 |
| Intervalle ≥ 7 jours | maîtrisée |
| Maîtrisée puis ratée | repasse « à réviser » |

Ordre de proposition : villes à réviser dues, puis révisions dues, puis la ville la plus peuplée jamais vue,
puis (s'il n'y a plus rien) de l'avance sur les révisions. Une ville déjà vue dans la journée n'est jamais
reproposée le même jour.

### Revoir les villes ratées

Bouton « Revoir les N villes ratées » (onglet Stats, sous les compteurs) : lance une série qui repasse une fois
chaque ville « à réviser », dans l'ordre de population, **même si elle a déjà été vue aujourd'hui** (exception
voulue à la règle du jour). Les villes réussies ne sont pas reproposées. Les réponses comptent normalement :
retrouvée, la ville passe « en cours » ; ratée à nouveau, elle reste « à réviser ». Le bandeau affiche
l'avancement (« Villes ratées · 3 / 21 ») et un lien « Arrêter ». La série survit à la fermeture de l'appli ;
à la fin, le rythme normal reprend.

## Statistiques

Onglet « Stats » : villes maîtrisées / en cours / à réviser, activité du jour, liste filtrable des villes,
et l'**objectif** : pourcentage de villes maîtrisées parmi celles jusqu'à Chartres (n° 194) incluse.
L'objectif se change à tout moment (« Changer d'objectif ») ; une fois atteint, l'appli propose d'en choisir un autre.

## Données

`data/cities.json` est généré par [`tools/build_cities.py`](tools/build_cities.py) (populations INSEE via
`@etalab/decoupage-administratif`, contours de communes simplifiés à ~40 m via `france-geojson`).
Les contours des communes nouvelles sont reconstitués par union de leurs communes déléguées.

`data/geo.json` est généré par [`tools/build_geo.py`](tools/build_geo.py) : petites régions agricoles (ministère de
l'Agriculture, via l'OFB), BD Carthage (Sandre), BD TOPO (IGN), OpenStreetMap (© contributeurs, ODbL) et france-geojson.

```bash
mkdir geo && cd geo
for f in communes arrondissements departements; do curl -LO https://raw.githubusercontent.com/gregoiredavid/france-geojson/master/$f.geojson; done
curl -o pra.json "https://wxs.ofb.fr/geoserver/referentiel/ows?version=2.0.0&service=WFS&request=GetFeature&typename=referentiel:ref_met_petite_region_agricole_masa_pol_3857&outputFormat=application/json&srsName=EPSG:4326"
for i in 1 2 3; do curl -o riv$i.json "https://services.sandre.eaufrance.fr/geo/sandre?SERVICE=WFS&VERSION=2.0.0&REQUEST=GetFeature&SRSNAME=EPSG:4326&TYPENAMES=sa:CoursEau_classe${i}_Carthage&OUTPUTFORMAT=geojson"; done
cd .. && pip install shapely && python3 tools/build_geo.py geo data/geo.json
```

Le fond « couleurs d'altitude » et les courbes vues de loin (`data/relief_*.webp`, `base_map.geojson`, `contours.geojson`) sont
générés par [`tools/build_relief.py`](tools/build_relief.py) : altitudes « Terrain Tiles » (AWS Open Data), Natural Earth,
france-geojson. L'ombrage, les courbes et l'hydrographie de près sont chargés en ligne (Terrain Tiles, IGN), sans clé.

```bash
pip install shapely pillow numpy scipy contourpy && python3 tools/build_relief.py geo
```

## Compiler

Prérequis : JDK 17+ et le SDK Android (plateforme 35), indiqué dans `local.properties` (`sdk.dir=...`).

```bash
./gradlew testDebugUnitTest   # tests unitaires (algorithme, données, géométrie)
./gradlew assembleDebug       # APK : app/build/outputs/apk/debug/app-debug.apk
```

## Captures d'écran (sans appareil)

![Question](docs/screenshots/1_question.jpg) ![Réponse](docs/screenshots/2_reponse_manquee.jpg) ![Stats](docs/screenshots/4_stats.jpg)

Interface rendue par Robolectric (rendu Android natif sur la JVM) ; la carte, qui utilise du code natif
MapLibre, est rendue à part avec MapLibre GL JS dans Chromium (même style, mêmes tuiles IGN) puis posée en fond.

```bash
cd tools/screenshots && npm pack maplibre-gl@4 && tar xzf maplibre-gl-*.tgz && cd -
node tools/screenshots/render.js "$PWD/tools/screenshots" /tmp/maps      # nécessite playwright + chromium
./gradlew testDebugUnitTest -Pscreenshots -PmapsDir=/tmp/maps          # écrit docs/screenshots/*.png
```
