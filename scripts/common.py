import re

def key(name):
    n = re.sub(r"\b(volleyball|national team|women|men)\b", " ", name.lower())
    n = " ".join(n.split())
    return CODES.get(n, n)

def prob(ra, rb, home=0):
    return 1 / (1 + 10 ** ((rb - ra - home) / 400))

def update(table, a, b, a_won, k, home=0):
    ra, rb = table.get(a, [1500, 0]), table.get(b, [1500, 0])
    d = k * (a_won - prob(ra[0], rb[0], home))
    table[a] = [round(ra[0] + d, 1), ra[1] + 1]
    table[b] = [round(rb[0] - d, 1), rb[1] + 1]

_C = """argentina:arg australia:aus austria:aut azerbaijan:aze belgium:bel brazil:bra bulgaria:bgr cameroon:cmr
canada:can chile:chl china:chn colombia:col croatia:hrv cuba:cub czechia:cze czech republic:cze denmark:dnk
dominican republic:dom egypt:egy estonia:est finland:fin france:fra germany:deu greece:grc hungary:hun india:ind
iran:irn italy:ita japan:jpn kazakhstan:kaz kenya:ken south korea:kor korea:kor mexico:mex netherlands:nld
peru:per philippines:phl poland:pol portugal:prt puerto rico:pri qatar:qat romania:rou russia:rus serbia:srb
slovakia:svk slovenia:svn spain:esp sweden:swe switzerland:che thailand:tha tunisia:tun turkey:tur turkiye:tur
ukraine:ukr united states:usa usa:usa venezuela:ven vietnam:vnm chinese taipei:tpe belarus:blr latvia:lva
montenegro:mne israel:isr algeria:dza costa rica:cri"""
CODES = dict(re.findall(r"\s*([a-z ]+?):([a-z]{3})", _C.replace("\n", " ")))
