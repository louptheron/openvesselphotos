/* eslint-disable sort-keys-fix/sort-keys-fix */
import type { Messages } from './en'

/** Non-breaking space, before « : ; ? ! » and inside « » in French */
const _ = ' '

/** "de Brest", "d’Auray", "du Guilvinec", "des Sables-d’Olonne", as on the server (PageTexts.French.of) */
export function of(name: string): string {
  if (name.startsWith('Le ')) {
    return `du ${name.slice(3)}`
  }
  if (name.startsWith('Les ')) {
    return `des ${name.slice(4)}`
  }

  return /^[aeiouyhàâäéèêëîïôöùûü]/i.test(name) ? `d’${name}` : `de ${name}`
}

export const fr: Messages = {
  language: {
    switchLabel: 'Show the website in English',
    switchText: 'EN'
  },
  layout: {
    navLabel: 'Principale',
    search: 'Recherche',
    api: 'API',
    contribute: 'Contribuer',
    footerCode: 'code',
    footerUnder: 'sous',
    footerPhotos: 'photos sous leurs propres licences libres',
    allVessels: 'Tous les navires',
    dataset: 'Télécharger les données',
    apiKey: 'Clé d’API',
    review: 'Modération',
    legal: 'Mentions légales'
  },
  common: {
    loading: 'Chargement…',
    sending: 'Envoi…',
    cancel: 'Annuler',
    optional: '(facultatif)',
    unnamedVessel: 'Navire sans nom',
    photos: (count: number) => `${count}${_}photo${count > 1 ? 's' : ''}`,
    noPhotoYet: 'Pas encore de photo',
    copied: 'Copié',
    reject: 'Refuser'
  },
  errors: {
    byCode: {
      CONFLICT: `Cette demande entre en conflit avec une donnée existante${_}: elle a déjà été traitée, ou la clé appartient à un autre navire.`,
      INVALID_IMAGE: `Image refusée${_}: elle doit être un JPEG ou un PNG d’au moins 320${_}×${_}200 pixels, de 15${_}Mo au plus.`,
      INVALID_INPUT: 'Certaines informations ne sont pas valides. Vérifiez le formulaire.',
      INVALID_KEY: `Ce CFR ou ce MMSI n’est pas valide (CFR${_}: 3 lettres et 9 caractères, MMSI${_}: 9 chiffres).`,
      NOT_FOUND: 'Introuvable.',
      TOO_MANY_REQUESTS: 'Trop de demandes. Réessayez dans quelques minutes.',
      UNAUTHORIZED: 'Mot de passe incorrect, ou session expirée.'
    },
    generic: 'Une erreur est survenue. Veuillez réessayer.'
  },
  home: {
    pageTitle: 'Open Vessel Photos — photos libres de n’importe quel navire, par CFR ou MMSI',
    searchPageTitle: (query: string) => `Recherche${_}: ${query}`,
    title: 'La photothèque libre des navires',
    lead: 'Cherchez par nom, CFR ou MMSI. Chaque photo est sous licence libre et réutilisable, avec son crédit.',
    searchFormLabel: 'Rechercher un navire',
    searchLabel: 'Rechercher par nom, CFR ou MMSI',
    searchPlaceholder: 'Nom, CFR (FRA000123456) ou MMSI (227000101)',
    searchPlaceholderShort: 'Nom, CFR ou MMSI',
    searchButton: 'Rechercher',
    try: 'Essayez',
    resultsLabel: 'Résultats',
    resultsFor: (query: string) => `Résultats pour «${_}${query}${_}»`,
    recentlyAdded: 'Ajoutés récemment',
    allVessels: 'Tous les navires',
    searchUnavailable: 'La recherche est indisponible pour le moment. Veuillez réessayer plus tard.',
    noMatch: (query: string) => `Aucun navire ne correspond à «${_}${query}${_}».`,
    noPhotoOfKey: (key: string) => `Pas encore de photo du ${key}.`,
    contributeFirst: 'Envoyez la première.',
    searchByKey: 'Cherchez par CFR ou MMSI pour être sûr, ou',
    contributeAPhoto: 'envoyez une photo',
    noPhotoAtAll: 'Pas encore de photo.',
    aboutTitle: 'À propos',
    aboutText:
      'Open Vessel Photos rassemble des photos de bateaux de pêche et d’autres navires, toutes sous licence libre, pour que chacun puisse mettre une image sur un nom ou une immatriculation. Certaines viennent de Wikimedia Commons et de Flickr, d’autres ont été envoyées par ceux qui les ont prises.',
    contributeText: 'Si vous avez photographié un navire, vous pouvez',
    contributeLink: 'ajouter votre photo',
    contributeEnd: '. Elle est mise en ligne après vérification par un bénévole.',
    apiText: `Chaque photo a une adresse fixe, construite à partir du CFR ou du MMSI de son navire. On peut l’afficher sur un autre site ou dans une application, sans compte ni clé${_}:`,
    apiMore: 'Les crédits, les licences et la recherche sont décrits dans la',
    apiLink: 'documentation de l’API',
    apiEnd: '.',
    datasetText: 'L’ensemble des données, avec chaque crédit et chaque licence, peut aussi être',
    datasetLink: 'téléchargé en JSON',
    datasetEnd: '.'
  },
  register: {
    title: 'Registre de la flotte de l’UE',
    type: 'Type',
    built: 'Construction',
    length: 'Longueur',
    engine: 'Moteur principal',
    tonnage: 'Jauge',
    mainGear: 'Engin principal',
    otherGears: 'Autres engins',
    callSign: 'Indicatif d’appel',
    port: 'Lieu d’immatriculation',
    /** French vessels are registered in a quartier maritime, the letters of their marking (LR: La Rochelle) */
    frenchPort: 'Quartier d’immatriculation',
    meters: value => `${value}${_}m`,
    power: (kilowatts, horsepower) => `${kilowatts}${_}kW (${horsepower}${_}ch)`,
    // 1 kW = 1,36 cheval-vapeur
    horsepowerPerKilowatt: 1.36,
    grossTonnage: value => `${value}${_}UMS`,
    yearAndAge: (year, age) => `${year} (il y a ${age}${_}ans)`,
    source: date =>
      date
        ? `Source${_}: registre de la flotte de l’UE, dernier import le ${date}.`
        : `Source${_}: registre de la flotte de l’UE, au dernier import.`,
    wikidataTitle: 'Données du navire',
    imo: 'Numéro IMO',
    wikidataSource: `Source${_}: Wikidata (CC0)`,
    gears: {
      DRB: 'Dragues remorquées',
      DRH: 'Dragues à main',
      DRM: 'Dragues mécanisées',
      FIX: 'Pièges',
      FPO: 'Casiers',
      FYK: 'Verveux',
      GEN: 'Filets maillants et emmêlants',
      GN: 'Filets maillants',
      GNC: 'Filets maillants encerclants',
      GND: 'Filets maillants dérivants',
      GNF: 'Filets maillants fixes (sur perches)',
      GNS: 'Filets maillants calés',
      GTN: 'Trémails et filets maillants combinés',
      GTR: 'Trémails',
      HMX: 'Machines de récolte',
      LA: 'Filets lamparo',
      LHM: 'Lignes à main et cannes mécanisées',
      LHP: 'Lignes à main et cannes',
      LL: 'Palangres',
      LLD: 'Palangres dérivantes',
      LLS: 'Palangres calées',
      LN: 'Filets soulevés',
      LNB: 'Filets soulevés manœuvrés du bateau',
      LNS: 'Filets soulevés manœuvrés du rivage',
      LTL: 'Lignes de traîne',
      LVT: 'Lignes verticales',
      LX: 'Hameçons et lignes',
      MDV: 'Plongée',
      MHI: 'Engins à main',
      MIS: 'Engins divers',
      OT: 'Chaluts à panneaux',
      OTB: 'Chaluts de fond à panneaux',
      OTM: 'Chaluts pélagiques à panneaux',
      OTT: 'Chaluts jumeaux à panneaux',
      PS: 'Sennes coulissantes',
      PS1: 'Sennes coulissantes à un bateau',
      PT: 'Chaluts bœufs',
      PTB: 'Chaluts bœufs de fond',
      PTM: 'Chaluts bœufs pélagiques',
      SB: 'Sennes de plage',
      SDN: 'Sennes danoises',
      SPR: 'Sennes à deux bateaux',
      SSC: 'Sennes écossaises',
      SX: 'Sennes',
      TB: 'Chaluts de fond',
      TBB: 'Chaluts à perche',
      TBS: 'Chaluts de fond à crevettes',
      TM: 'Chaluts pélagiques',
      TMS: 'Chaluts pélagiques à crevettes',
      TX: 'Autres chaluts'
    },
    vesselTypes: {
      DO: 'Dragueur',
      GO: 'Fileyeur',
      LL: 'Palangrier',
      LO: 'Ligneur',
      LP: 'Canneur',
      MO: 'Navire polyvalent',
      NO: 'Navire de pêche au filet soulevé',
      SO: 'Senneur',
      TO: 'Chalutier',
      TT: 'Chalutier pêche arrière',
      WO: 'Caseyeur'
    }
  },
  chart: {
    commons: 'Commons',
    creditsIntro: `Photos sur la carte${_}:`,
    creditsBy: 'par',
    creditsOutro: ', recadrées, depuis Wikimedia Commons.'
  },
  vesselCard: {
    photoAlt: (vessel: string, port: string | null, credit: string) =>
      `${vessel}${port ? `, ${port}` : ''}, par ${credit}`
  },
  vessel: {
    source: 'Source',
    related: 'Autres navires',
    relatedFromPort: (port: string) => `Autres navires de ${port}`,
    pageTitle: (vessel: string, photoCount: number, details: string[]) =>
      `${vessel} — ${photoCount ? `${photoCount} photo${photoCount === 1 ? '' : 's'}` : 'photos du navire'}` +
      details.map(detail => ` · ${detail}`).join(''),
    notFoundPageTitle: (key: string) => `Aucun navire avec le ${key}`,
    summary: s =>
      `${s.name} est un ${s.vesselType?.toLowerCase() ?? 'navire'}` +
      (s.length ? ` de ${s.length}${_}m` : '') +
      (s.yearBuilt ? `, construit en ${s.yearBuilt}` : '') +
      (s.port ? `, immatriculé à ${s.port}` : '') +
      (s.country ? `, pavillon${_}: ${s.country}` : '') +
      '.' +
      (s.mainGear ? ` Engin principal${_}: ${s.mainGear.toLowerCase()}.` : ''),
    otherNames: (names: string) => `Aussi connu sous le nom de ${names}`,
    notFoundTitle: (key: string) => `Aucun navire avec le ${key} pour l’instant`,
    unavailable: 'Indisponible',
    notFoundText: 'Personne n’en a encore partagé de photo.',
    contributeFirst: 'Envoyez la première photo',
    invalidKey: (keyType: string) => `Ce ${keyType} ne semble pas valide.`,
    backToSearch: 'Retour à la recherche',
    tryLater: 'Veuillez réessayer plus tard.',
    breadcrumb: 'Fil d’Ariane',
    search: 'Recherche',
    photoAlt: (vessel: string, vesselType: string | undefined, place: string | null, credit: string) =>
      [vessel, vesselType?.toLowerCase(), place && `à ${place}`].filter(Boolean).join(', ') + `, par ${credit}`,
    photoOf: (n: number, count: number) => `Photo ${n} sur ${count}`,
    taken: (date: string) => `prise le ${date}`,
    noPhotoOf: (name: string) => `Pas encore de photo de ${name}.`,
    addFirstPhoto: 'Envoyer la première photo',
    photosLabel: 'Photos de ce navire',
    showPhoto: (n: number) => `Afficher la photo ${n}`,
    addPhoto: 'Ajouter une photo',
    reportPhoto: (n: number) => `Signaler la photo ${n}`,
    flag: (flag: string) => `Pavillon · ${flag} (d’après le CFR)`,
    useThisPhoto: 'Utiliser cette photo',
    creditLine: 'Ligne de crédit — exigée par la licence',
    creditLineOptional: `${_}(facultative pour cette licence, mais appréciée)`,
    imageSize: 'Taille de l’image',
    sizeFull: 'Originale',
    imageUrl: 'URL de l’image, avec l’une ou l’autre clé',
    copyCreditAndUrl: 'Copier le crédit et l’URL',
    json: 'JSON de ce navire',
    history: 'Historique',
    historyDate: 'Date',
    historyChange: 'Modification',
    historyBy: 'Par',
    historyEvent: event => {
      switch (event.type) {
        case 'VESSEL_ADDED':
          return 'Navire ajouté'
        case 'PHOTO_PUBLISHED':
          return `Photo ${event.photoNumber} publiée (${event.licence})`
        case 'KEY_LINKED':
          return event.linkedTo ? `${event.key} associé au ${event.linkedTo}` : `${event.key} ajouté`
        default:
          return event.description
      }
    }
  },
  keyLink: {
    thanks: (keyType: string) => `Merci${_}! Le ${keyType} sera ajouté après vérification.`,
    open: (keyType: string) => `Vous connaissez son ${keyType}${_}? Proposez-le`,
    yourName: 'Votre nom (facultatif)',
    submit: (keyType: string) => `Proposer ce ${keyType}`
  },
  homePort: {
    label: 'Port d’attache',
    sources: {
      GFW: 'déduit de ses escales',
      IMPORT: 'où il est vu à quai le plus souvent',
      MANUAL: 'vérifié',
      REGISTER: 'port de son quartier d’immatriculation',
      RETURNS: 'où il est vu le plus souvent'
    },
    open: `Mauvais port${_}?`,
    openWithout: `Vous connaissez son port d’attache${_}? Indiquez-le`,
    port: 'Port où il est basé',
    portPlaceholder: 'Tapez le nom d’un port',
    unknownPort: 'Choisissez un port dans la liste.',
    comment: `Comment le savez-vous${_}? (facultatif)`,
    commentPlaceholder: 'Par ex. je le vois à quai chaque semaine',
    yourName: 'Votre nom (facultatif)',
    submit: 'Proposer ce port',
    thanks: (port: string) => `Merci${_}! ${port} sera son port d’attache après vérification.`
  },
  report: {
    reasons: {
      WRONG_VESSEL: 'Ce n’est pas ce navire',
      COPYRIGHT: 'C’est ma photo / elle n’est pas sous licence libre',
      PRIVACY: 'Elle montre des personnes ou des informations privées',
      OTHER: 'Autre'
    },
    thanks: (n: number) => `Merci, un modérateur va examiner la photo ${n}.`,
    title: (n: number) => `Signaler la photo ${n}`,
    reason: 'Motif',
    details: 'Précisions (facultatif)',
    submit: 'Envoyer le signalement'
  },
  contribute: {
    pageTitle: 'Envoyer une photo de navire',
    cfrHint: 'Code pays de 3 lettres et 9 caractères, du registre de la flotte de l’UE.',
    cfrLabel: 'Numéro CFR',
    mmsiHint: '9 chiffres, l’identité radio affichée par l’AIS.',
    mmsiLabel: 'Numéro MMSI',
    licences: {
      'CC-BY-4.0': 'Tout le monde peut la réutiliser en vous créditant.',
      'CC-BY-SA-4.0': 'Réutilisation avec crédit, modifications partagées à l’identique.',
      'CC0-1.0': 'Domaine public. Aucun crédit exigé.'
    },
    fileTooLarge: `Ce fichier dépasse 15${_}Mo.`,
    thanksTitle: `Merci${_}!`,
    thanksText: (vessel: string) =>
      `Votre photo de ${vessel} est dans la file de modération. Elle sera publiée après vérification par un bénévole.`,
    sendAnother: 'Envoyer une autre photo',
    backTo: (vessel: string) => `Retour à ${vessel}`,
    theVessel: 'la fiche du navire',
    title: 'Envoyer une photo',
    lead: 'Votre propre photo, une licence libre, et le CFR ou le MMSI du navire. Elle est publiée après vérification par un bénévole.',
    step1: `1 · Quel navire${_}?`,
    keysHint: 'Remplissez l’un des deux, ou les deux si vous les connaissez.',
    keysConflict: `Ce CFR et ce MMSI sont ceux de deux navires différents${_}: vérifiez-les.`,
    matches: 'Correspond à',
    anUnnamedVessel: 'un navire sans nom',
    noVesselYet: 'Aucun navire avec cet identifiant pour l’instant — il sera créé quand votre photo sera validée.',
    vesselName: 'Nom du navire',
    vesselNamePlaceholder: 'ex. Ker Avel',
    step2: '2 · La photo',
    yourUpload: 'Votre fichier',
    choosePhoto: 'Choisir une photo',
    fileHint: `JPEG ou PNG · navire bien visible · 15${_}Mo maximum`,
    dateTaken: 'Date de prise de vue',
    place: 'Lieu',
    placePlaceholder: 'ex. port de Concarneau',
    step3: '3 · Crédit et licence',
    creditAs: 'Créditer comme',
    creditPlaceholder: 'Votre nom ou pseudonyme',
    creditHint: `Laissez vide pour une contribution anonyme${_}: la photo sera créditée «${_}Contributeur openvesselphotos${_}».`,
    otherLicences: `Ou une autre licence${_}:`,
    licence: 'Licence',
    rights: (licence: string) => `J’ai pris cette photo, ou je détiens le droit de la publier sous ${licence}.`,
    email: 'E-mail',
    emailHint: '(facultatif, visible seulement par les modérateurs s’ils ont une question)',
    submit: 'Envoyer pour vérification',
    noAccount: 'Aucun compte nécessaire.',
    nextTitle: 'Et ensuite',
    nextReceived: 'Reçue.',
    nextReceivedText: 'Votre photo attend dans la file de modération.',
    nextReviewed: 'Vérifiée.',
    nextReviewedText: 'Un bénévole vérifie que le navire correspond à son identifiant et que la licence est claire.',
    nextPublished: 'Publiée.',
    nextPublishedText: 'En ligne sur le site et dans l’API, sous le CFR comme sous le MMSI.',
    tipsTitle: 'Une bonne photo de navire',
    tips: [
      'La coque entière dans le cadre, de profil si possible',
      'Le nom ou l’immatriculation lisible',
      'Pas de visages en gros plan',
      'Uniquement des photos que vous avez prises'
    ],
    exif: 'Les données de localisation (EXIF/GPS) sont supprimées de chaque photo.',
    scripts: `Vous préférez les scripts${_}?`,
    scriptsEnd: 'fait la même chose.'
  },
  apiKey: {
    pageTitle: 'Demander une clé d’API',
    title: 'Demander une clé d’API',
    lead: `La lecture de l’API est libre et gratuite. Une clé d’API n’est nécessaire que pour envoyer des données par script${_}: envoyer des photos, proposer des identifiants ou signaler des photos avec des requêtes POST.`,
    received: 'Demande reçue.',
    receivedText: (email: string) =>
      `Un modérateur enverra votre clé d’API à ${email} une fois votre demande acceptée.`,
    name: 'Votre nom',
    email: 'E-mail',
    emailHint: 'La clé est envoyée à cette adresse.',
    organisation: 'Organisation ou projet',
    use: `À quoi va-t-elle vous servir${_}?`,
    usePlaceholder: 'ex. Importer les photos prises par l’équipe du port, environ 50 par mois.',
    terms:
      'Je n’enverrai que des photos que leurs auteurs ont accepté de publier sous licence libre, avec leur crédit.',
    submit: 'Demander une clé',
    howTitle: 'Comment l’utiliser',
    howHeader: `Envoyez la clé dans l’en-tête x-api-key de vos requêtes POST, et si vous le souhaitez de vos GET, pour qu’on reconnaisse votre application${_}:`,
    howSecret: `Gardez-la secrète${_}: ne la mettez jamais dans une page web ou une application mobile. Tout ce qui est envoyé reste vérifié avant publication. Voir la`,
    apiDocs: 'documentation de l’API'
  },
  docs: {
    pageTitle: 'API gratuite de photos de navires, par CFR ou MMSI',
    chip: 'API v1 · sans clé',
    title: 'L’API de photos de navires',
    lead: `Le CFR et le MMSI sont deux identifiants à part entière${_}: chaque URL existe sous l’un comme sous l’autre et renvoie le même navire et les mêmes photos. Un navire peut avoir un identifiant ou les deux — un navire hors UE avec seulement un MMSI fonctionne tout aussi bien.`,
    keyCfr: 'Identifiant · CFR (registre de la flotte de l’UE)',
    keyMmsi: 'Identifiant · MMSI (identité radio)',
    endpoints: 'Points d’accès',
    endpointDescriptions: [
      `Le navire, ses deux identifiants, son immatriculation et son port, ses caractéristiques du registre de la flotte de l’UE (register${_}: année de construction, longueur, moteur, jauge, engins en codes FAO, indicatif d’appel), toutes ses photos publiées avec crédit et licence, et des navires proches avec photos (même port, sinon même pavillon).`,
      'La photo principale, en image, prête pour une balise <img>. ?size=320|800|full (800 par défaut).',
      `Une photo précise${_}; le même n sous l’un ou l’autre identifiant est le même fichier. Même paramètre ?size.`,
      'Recherche par nom, port, immatriculation, ou début de CFR ou de MMSI. 24 résultats au plus.',
      'Les navires dont les photos ont été publiées le plus récemment. ?limit=12 (48 au plus).',
      `Tous les navires avec photos, par nom, 100 par page, avec le nombre de pages et le total. Filtres facultatifs${_}: flag (ISO alpha-3, d’après le CFR ou sinon le MMSI), port, vesselType, mainGear.`,
      `Les valeurs de ces filtres, avec leur nombre de navires${_}; les pavillons ont aussi leur code ISO alpha-2 countryCode.`,
      `Toutes les données${_}: chaque navire avec les URL, crédits et licences de ses photos.`,
      `Envoyer une photo (multipart${_}: file, credit?, licence, takenOn?, place?, email?, contributorId?, app?, vesselName?, et mmsi? sous un CFR ou cfr? sous un MMSI), sous l’identifiant que vous connaissez. Sans credit, la photo est créditée «${_}Contributeur openvesselphotos${_}». Publiée après vérification. Nécessite une clé d’API.`,
      `Les photos d’un contributorId envoyées avec votre clé, des plus anciennes aux plus récentes${_}: celles en attente de vérification (jusqu’à leur vérification), et celles publiées ou refusées dont la vérification n’a pas encore été vue${_}: id, status (PENDING|APPROVED|REJECTED), submittedAt, reviewedAt, cfr, mmsi, vesselName, urls, rejectReason. Nécessite une clé d’API.`,
      `Marquer la vérification d’une photo comme vue par son contributeur${_}: elle n’est plus renvoyée par la requête précédente. Nécessite une clé d’API.`,
      'Proposer l’identifiant manquant, ex. {"keyType": "cfr", "key": "FRA000123456"}. Appliqué après vérification. Nécessite une clé d’API.',
      `Signaler une photo${_}: {"reason": "WRONG_VESSEL|COPYRIGHT|PRIVACY|OTHER", "message": "…"}. Nécessite une clé d’API.`,
      `Demander une clé d’API${_}: {"name", "email", "organisation"?, "intendedUse"}. Envoyée par e-mail une fois acceptée.`
    ],
    example: 'Exemple',
    errorsIntro: 'Les erreurs sont renvoyées sous la forme',
    errorsOutro: 'avec un statut 400, 404 ou 409.',
    apiKeyTitle: 'Clé d’API',
    apiKeyText1: `Les requêtes POST nécessitent une clé d’API dans l’en-tête x-api-key${_}:`,
    apiKeyLink: 'demandez-en une',
    apiKeyText2: ', c’est gratuit. Sans elle, elles renvoient une erreur 401.',
    apiKeyGet: `Les GET sont libres, sans clé. Une application qui a une clé peut tout de même l’envoyer avec ses GET, téléchargements de photos compris${_}: ses requêtes sont alors comptées à son nom. Une clé invalide est ignorée.`,
    apiKeyContributorId: `Pour distinguer les photos de vos utilisateurs, envoyez contributorId${_}: un identifiant pseudonyme et stable de l’auteur dans votre application (1 à 64 lettres, chiffres, - ou _), jamais un e-mail ni un nom, par exemple un HMAC de votre identifiant interne avec une clé secrète que vous gardez. Seuls les relecteurs le voient. Une photo prise en service par une administration française est envoyée sous Licence Ouverte 2.0${_}:`,
    apiKeyContributeLink: `Vos utilisateurs peuvent aussi envoyer leurs photos depuis ce site${_}: faites un lien vers la page de contribution avec l’identifiant public de votre application (donné avec votre clé, ce n’est pas un secret) et leur contributorId. Leurs photos sont alors les vôtres, comme celles envoyées avec votre clé, et elles sont renvoyées par GET /v1/submissions?contributorId= dès leur envoi, puis avec leur vérification. Quiconque connaît un contributorId peut envoyer des photos en son nom${_}: raison de plus pour un identifiant impossible à deviner${_}:`,
    rateLimitsTitle: 'Limites de débit',
    rateLimitsText: `Jusqu’à 600${_}GET par minute et par IP, et 1${_}000${_}POST par heure et par clé d’API. Chaque réponse indique où vous en êtes dans X-RateLimit-Limit, X-RateLimit-Remaining et X-RateLimit-Reset (en secondes). Au-delà, les requêtes renvoient une erreur 429 avec un en-tête Retry-After. Besoin de plus${_}? Téléchargez toutes les données depuis /v1/export.json, ou demandez une limite plus haute.`,
    chips: ['CORS activé', 'Lecture sans clé d’API', 'Toujours afficher le crédit'],
    licencesTitle: 'Licences',
    licencesText:
      'Chaque photo est publiée par son auteur sous l’une de ces licences. Réutilisez-la librement, en affichant la ligne de crédit fournie dans attribution quand la licence l’exige.',
    licenceBy: '— réutilisation avec crédit.',
    licenceBySa: '— réutilisation avec crédit, modifications partagées sous la même licence.',
    licenceCc0: '— domaine public, aucun crédit exigé.',
    licenceEtalab: `— licence des administrations françaises, pour les photos prises en service${_}: réutilisation en citant la source. Compatible avec CC BY 4.0.`,
    licenceOlder:
      'Les photos importées de Wikimedia Commons ou de Flickr gardent leur propre licence, qui peut aussi être une version plus ancienne de celles-ci (CC BY ou CC BY-SA 1.0 à 3.0) ou le domaine public.',
    selfHostTitle: 'L’héberger soi-même',
    selfHostText:
      'Le service tient en un conteneur (Spring Boot, qui sert l’API et cette application web) et une base PostgreSQL, qui stocke aussi les images. Renseignez OPENVESSELPHOTOS_DATABASE_URL et OPENVESSELPHOTOS_ADMIN_PASSWORD, puis lancez-le.'
  },
  vessels: {
    pageTitle: (page: number, pageCount: number) =>
      `Tous les navires avec photos${pageCount > 1 ? ` — page ${page} sur ${pageCount}` : ''}`,
    title: 'Tous les navires avec photos',
    lead: (total: number) => `${total} navire${total > 1 ? 's' : ''}, par nom.`,
    pagination: 'Pages',
    previous: '← Précédente',
    next: 'Suivante →',
    pageOf: (page: number, pageCount: number) => `Page ${page} sur ${pageCount}`,
    filteredTitle: 'Navires avec photos',
    quartierTitle: (port: string) => `Navires du quartier d’immatriculation ${of(port)}`,
    filters: 'Filtres',
    flag: 'Pavillon',
    any: 'Tous',
    clearFilters: 'Effacer les filtres',
    noMatch: 'Aucun navire ne correspond à ces filtres.',
    unavailable: 'La liste des navires est indisponible pour le moment. Veuillez réessayer plus tard.'
  },
  notFound: {
    title: 'Page introuvable',
    text: 'Cette page n’existe pas.',
    link: 'Rechercher des photos de navires'
  },
  legal: {
    pageTitle: 'Mentions légales',
    title: 'Mentions légales',
    publisher: 'Éditeur',
    publisherText: `Open Vessel Photos est édité à titre personnel par Loup Theron. Contact${_}:`,
    director: 'Directeur de la publication',
    host: 'Hébergeur',
    hostText:
      'Scalingo SAS, 13 rue Jacques Peirotes, 67000 Strasbourg, France (SIRET 808 665 483 00034). Les serveurs et les données sont en France, à Paris, chez 3DS Outscale.',
    content: 'Photos et code',
    contentText: `Chaque photo appartient à son auteur, et est publiée sous la licence libre qu’il a choisie, avec son crédit. Le code du site est libre, sous licence AGPL-3.0${_}:`,
    sourceCode: 'code source',
    personalData: 'Données personnelles',
    personalDataText: [
      `Le site ne dépose aucun cookie chez ses visiteurs et ne les suit pas${_}: il compte seulement les pages vues, sans adresse IP ni identifiant. Le choix de la langue est gardé dans votre navigateur seulement.`,
      'L’adresse e-mail donnée avec une photo ou une demande de clé d’API sert seulement à y répondre, et n’est jamais publiée. Le crédit d’une photo et le nom donné avec un port d’attache proposé sont publiés.'
    ],
    rightsText: 'Pour accéder à vos données, les corriger ou les effacer (RGPD), écrivez à'
  },
  admin: {
    adminTitle: 'Administration',
    contents: 'Sommaire',
    sections: {
      auctionSales: 'Ventes en criée',
      auctionMonthlySales: 'Saisons des criées',
      fishingGrounds: 'Zones de pêche des ports',
      homePorts: 'Ports d’attache (fichier)',
      homePortsFromPortReturns: 'Ports d’attache par les retours au port',
      homePortsCheck: 'Vérifier les ports d’attache',
      homePortsFromVisits: 'Ports d’attache par les escales',
      homePortsFromRegistration: 'Ports d’attache par les quartiers',
      owners: 'Armateurs',
      photoNotes: 'Notes des photos',
      photos: 'Importer des photos',
      portPositions: 'Positions des ports',
      review: 'Contributions à relire',
      vessels: 'Importer des navires',
      wikidata: 'Compléter avec Wikidata'
    },
    effects: {
      completes: 'Complète, sans rien écraser',
      decides: 'Publie ou rejette',
      publishes: 'Publie sans relecture',
      readOnly: 'Ne modifie rien',
      recomputes: 'Recalcule',
      replacesAll: 'Remplace tout',
      updatesListed: 'Modifie les lignes du fichier'
    },
    siteAreas: {
      portPages: 'pages des ports (La Pêche française)',
      portsMap: 'carte des ports (La Pêche française)',
      vesselPages: 'pages des navires (Open Vessel Photos)'
    },
    shownOn: 'Visible sur',
    uses: 'S’appuie sur',
    runAgainAfter: 'Relancer ensuite',
    alsoAffects: 'Change aussi',
    groups: {
      ports: {
        text: `Les données du site des ports. Les ports d’attache du fichier sont la base${_}: les positions, les tâches Global Fishing Watch et les criées s’appuient dessus. Après un nouveau fichier de ports d’attache, relancez les étapes qui suivent.`,
        title: `La Pêche française${_}: ports, flotte et criées`
      },
      review: {
        text: 'Les photos, liens, ports d’attache et signalements envoyés par les contributeurs, et les demandes de clé d’API.',
        title: 'Relecture'
      },
      vessels: {
        text: `Les données de la photothèque, dans cet ordre${_}: les navires, puis les photos, puis ce qui les complète.`,
        title: `Open Vessel Photos${_}: navires et photos`
      }
    },
    homePortsText: `Un CSV avec les colonnes cfr, vessel_name, port_locode, port_name, port_country, observations_total, observations_at_port et mean_distance_km. Remplace tous les ports d’attache importés et crée les ports absents${_}; les ports d’attache trouvés par les escales sont gardés pour les navires absents du fichier.`,
    homePortsFromPortReturnsText: `Un CSV avec les colonnes cfr, port_locode et returns (le nombre de retours du navire à ce port). Chaque navire reçoit le port où il est rentré le plus souvent, prioritaire sur toutes les autres sources sauf les corrections des visiteurs. Les navires rentrés aussi souvent à deux ports sont laissés de côté. Remplace tous les ports d’attache du fichier de retours au port précédent${_}; les ports absents de la carte sont créés avec leur LOCODE pour nom.`,
    portPositionsText: `Un CSV avec les colonnes locode, latitude et longitude${_}: place les ports sur la carte. Seuls les ports du fichier changent. Un port sans position n’est pas sur la carte, et les escales n’y sont pas rattachées.`,
    vesselOwnersText:
      'Un CSV avec les colonnes cfr, armateur, groupe et source (un lien public). Remplace tous les armateurs.',
    pageTitle: 'Modération',
    queueTitle: 'File de modération',
    statistics: 'Statistiques',
    signOut: 'Se déconnecter',
    loginTitle: 'Modération',
    loginText: 'Connectez-vous avec le mot de passe d’administration pour vérifier les contributions.',
    password: 'Mot de passe d’administration',
    signIn: 'Se connecter',
    queueLabel: 'File',
    tabs: {
      photos: 'Photos',
      keyLinks: 'Identifiants',
      homePorts: 'Ports d’attache',
      reports: 'Signalements',
      apiKeys: 'Clés d’API'
    },
    rejectReasons: [
      'Le navire ne correspond pas à l’identifiant',
      'Ce n’est pas une photo du contributeur',
      'Mauvaise qualité ou navire peu visible',
      'Doublon d’une photo existante',
      'Autre'
    ],
    reportReasons: {
      COPYRIGHT: 'Droit d’auteur / licence',
      OTHER: 'Autre',
      PRIVACY: 'Personnes ou informations privées',
      WRONG_VESSEL: 'Mauvais navire'
    },
    requested: (date: string) => `Demandée le ${date}`,
    organisation: 'Organisation ou projet',
    approveKey: 'Accepter et créer la clé',
    apiKeyRequest: 'demande de clé d’API',
    knownKey: 'Identifiant connu',
    suggestedKey: 'Identifiant proposé',
    suggestedBy: (date: string, by: string) => `Proposé le ${date} par ${by}`,
    anonymous: 'anonyme',
    linkChecks: ['Les deux identifiants figurent dans un registre public', 'Même nom de navire et même pavillon'],
    linkKeys: 'Associer les identifiants',
    currentPort: 'Port d’attache actuel',
    suggestedPort: 'Port proposé',
    noHomePort: 'Aucun',
    onlyOnPortsSite: 'Absent d’Open Vessel Photos : uniquement sur le site des ports',
    homePortChecks: [
      'Vu à ce port sur ses positions AIS récentes ou des photos',
      'Le commentaire est plausible (armateur, presse locale, capitainerie)'
    ],
    moveToPort: (port: string) => `Le rattacher à ${port}`,
    addKey: (key: string) => `Ajouter le ${key}`,
    newPhoto: 'Nouvelle photo',
    firstPhoto: 'Première photo · crée le navire',
    reported: (date: string, n: number | null, credit: string, licence: string) =>
      `Signalée le ${date} · photo ${n} de ${credit} (${licence})`,
    reason: 'Motif',
    removePhoto: 'Retirer la photo',
    dismissReport: 'Classer le signalement',
    reportSubtitle: (reason: string, n: number | null) => `Signalement · ${reason} · photo ${n}`,
    nothingToReview: 'Rien à vérifier ici.',
    pendingItems: 'Éléments en attente',
    newVessel: 'Nouveau navire',
    submitted: (date: string, by: string) => `Envoyée le ${date} par ${by}`,
    sentWithKey: (name: string) => ` · envoyée avec la clé d’API de ${name}`,
    contributor: (id: string) => ` · contributeur ${id}`,
    submittedKey: 'Identifiant envoyé',
    licence: 'Licence',
    taken: 'Prise',
    size: 'Taille',
    vesselName: 'Nom du navire',
    photoChecks: [
      'Le navire de la photo correspond à l’identifiant',
      'Le contributeur l’a vraisemblablement prise lui-même',
      'Pas de visages en gros plan ni d’informations privées',
      'Pas un doublon'
    ],
    checklist: 'Points à vérifier',
    rejectWhy: `En cas de refus, pourquoi${_}?`,
    approvePhoto: 'Accepter et publier',
    previewAlt: 'Aperçu de la contribution',
    keyCreatedFor: (name: string) => `Clé d’API créée pour ${name}`,
    sendItNow: `Envoyez-la maintenant${_}: elle ne sera plus affichée.`,
    emailIt: (email: string) => `L’envoyer à ${email}`,
    copyKey: 'Copier la clé',
    done: 'Terminé',
    emailSubject: 'Votre clé d’API Open Vessel Photos',
    emailBody: (name: string, key: string, publicId: string | null, docsUrl: string) =>
      `Bonjour ${name},\n\nVotre demande de clé d’API a été acceptée. Voici votre clé${_}:\n\n${key}\n\nEnvoyez-la dans l’en-tête x-api-key de vos requêtes POST (et, si vous le souhaitez, de vos GET), et gardez-la secrète. Documentation${_}: ${docsUrl}\n` +
      (publicId
        ? `\nL’identifiant public de votre application, pour envoyer vos utilisateurs vers la page de contribution (ce n’est pas un secret)${_}: ${publicId}\n`
        : ''),
    activeKeys: 'Clés d’API actives',
    noActiveKey: 'Aucune clé active.',
    keyColumns: {
      name: 'Nom',
      email: 'E-mail',
      key: 'Clé',
      created: 'Créée le',
      lastUsed: 'Dernière utilisation',
      actions: 'Actions'
    },
    revoke: 'Révoquer',
    importTitle: 'Importer des navires',
    importText1: 'Crée des navires sans photo, pour que leur page existe et puisse être trouvée. Accepte un export du',
    importRegister: 'registre de la flotte de l’UE',
    importText2: `(CSV, dernier état des navires d’un pays${_}: ceux sortis de flotte, détruits ou exportés sont écartés), ou un CSV avec les colonnes cfr, mmsi, name, registration, port. Les navires existants ne sont jamais écrasés${_}: seules leurs données manquantes sont complétées. 15${_}Mo maximum.`,
    csvFile: 'Fichier CSV',
    importing: 'Import…',
    import: 'Importer',
    wikidataImportTitle: 'Compléter les navires depuis Wikidata',
    wikidataImportText: `Cherche chaque navire avec photos et MMSI sur Wikidata (CC0), et enregistre son numéro IMO, son type, son année, sa longueur et ses autres noms (par exemple un ancien nom), affichés sur sa page. Tourne en arrière-plan, par lots de 200 navires${_}; les navires inconnus de Wikidata gardent leurs données. Peut être relancé à tout moment pour rafraîchir les données.`,
    wikidataImportStart: 'Lancer',
    wikidataImportProgress: s =>
      `${s.done} / ${s.total} navires${_}: ${s.found} trouvés sur Wikidata, ${s.failed} en échec.`,
    photoImportTitle: 'Importer des photos',
    photoImportText: `Publie sans relecture des photos sous licence libre, venant par exemple de Wikimedia Commons. Colonnes du CSV${_}: mmsi et/ou cfr, vessel_name, author, licence, file_page (page de la photo d’origine), image_1600_url et, en option, date et note (affichée avec la photo). Les images sont téléchargées depuis Wikimedia Commons ou Flickr une à une, en arrière-plan${_}: cela peut prendre quelques heures. Les photos déjà importées sont ignorées${_}: le même fichier peut être renvoyé après une interruption.`,
    photoImportRunning: 'Import en cours…',
    photoImportFinished: 'Dernier import terminé.',
    photoImportProgress: s =>
      `${s.done} / ${s.total} photos${_}: ${s.imported} importées, ${s.alreadyImported} déjà présentes, ${s.failed} en échec. ${s.invalid} lignes invalides ignorées.`,
    stopImport: 'Arrêter',
    photoNotesTitle: 'Notes des photos',
    photoNotesText: `Définit les notes affichées avec les photos publiées, par exemple «${_}Photographié sous son ancien nom LE CRI DES FLOTS${_}». Colonnes du CSV${_}: cfr (ou mmsi), n (le numéro de la photo) et note. Une note vide la supprime.`,
    setNotes: 'Définir les notes',
    photoNotesResult: r =>
      `${r.read}${_}lignes lues${_}: ${r.updated}${_}notes définies, ${r.unchanged}${_}déjà à jour, ${r.errors.length}${_}erreurs.`,
    portsImportTitle: 'Site des ports',
    portsImportText: `La carte des navires de pêche français par port d’attache, sur son propre domaine. Ports d’attache${_}: un CSV avec les colonnes cfr, vessel_name, port_locode, port_name, port_country, observations_total, observations_at_port et mean_distance_km, qui remplace tous les ports d’attache. Positions${_}: un CSV avec les colonnes locode, latitude et longitude, pour placer les ports sur la carte. Armateurs${_}: un CSV avec les colonnes cfr, armateur, groupe et source (un lien), qui remplace tous les armateurs.`,
    homePortsFile: 'Ports d’attache',
    portPositionsFile: 'Positions',
    vesselOwnersFile: 'Armateurs',
    vesselOwnersResult: r => `${r.read}${_}lignes lues${_}: ${r.imported}${_}armateurs, ${r.skipped}${_}ignorées.`,
    fishingActivityTitle: 'Zones de pêche des ports',
    fishingActivityText: `Où les navires du site des ports ont pêché ces 12 derniers mois, pour la carte de chaque port et de chaque navire${_}: leurs opérations de pêche sur Global Fishing Watch, cumulées par maille d’environ 5${_}km, et leurs dernières escales. Les navires sont cherchés par MMSI, indicatif d’appel, puis nom, une fois par mois${_}; les petits navires sans AIS ne sont pas trouvés. Tourne en arrière-plan, environ 3${_}requêtes par navire${_}: à relancer chaque mois environ.`,
    fishingActivityStart: 'Synchroniser',
    fishingActivityProgress: s =>
      `${s.done}/${s.total}${_}navires${_}: ${s.found}${_}trouvés sur Global Fishing Watch, ${s.withFishing}${_}avec de la pêche et ${s.withPortVisits}${_}avec des escales ces 12 derniers mois, ${s.failed}${_}en échec.`,
    homePortsCheckTitle: 'Vérifier les ports d’attache par les escales',
    homePortsCheckText: `Contre-vérifie les ports d’attache importés${_}: le port où chaque navire a fait le plus d’escales sur un an, d’après ses positions sur Global Fishing Watch, comparé à son port d’attache importé. Ne modifie aucun port d’attache${_}: vérifiez les navires ci-dessous. Seuls les navires équipés d’AIS peuvent être vérifiés${_}; environ 2${_}requêtes par navire.`,
    homePortsCheckPort: 'Port (LOCODE, facultatif)',
    homePortsCheckStart: 'Vérifier',
    homePortsCheckProgress: s => `${s.done}/${s.total}${_}navires vérifiés, ${s.failed}${_}en échec.`,
    homePortsCheckResults: {
      AGREES: 'même port',
      DISAGREES: 'autre port',
      NEARBY: 'port voisin',
      NOT_FOUND: 'non trouvés',
      NOT_ON_THE_MAP: 'port absent de la carte',
      TOO_FEW_VISITS: 'trop peu d’escales'
    },
    homePortsCheckToReview: count => `À vérifier${_}: ${count}${_}navires ont surtout fréquenté un autre port`,
    homePortsCheckDownload: 'Télécharger tous les résultats (CSV)',
    homePortsCheckVessel: 'Navire',
    homePortsCheckImported: 'Port importé',
    homePortsCheckVisited: 'Port le plus fréquenté',
    homePortsCheckVisits: 'Escales sur un an',
    homePortsCheckVisitsCell: (atVisited, atImported, total) =>
      `${atVisited}${_}là, ${atImported}${_}au port importé, sur ${total}`,
    homePortsFromPortVisitsTitle: 'Ports d’attache par les escales',
    homePortsFromPortVisitsText: `Donne un port d’attache aux navires français du registre de la flotte de l’UE qui n’en ont pas${_}: le port français où chacun a fait le plus d’escales sur un an (ou un autre port à défaut), d’après ses positions sur Global Fishing Watch, quand ce port est sur la carte. Les navires sont cherchés par MMSI, indicatif d’appel, puis nom${_}; les petits navires sans AIS ne sont pas trouvés. Tourne en arrière-plan, environ 3${_}requêtes par navire. Les ports d’attache importés restent prioritaires.`,
    homePortsFromPortVisitsStart: 'Lancer',
    homePortsFromRegistrationText: `Faute de mieux, donne aux navires français du registre de la flotte de l’UE encore sans port d’attache le port de leur quartier d’immatriculation (le «${_}Place of registration${_}» du registre)${_}: le port de la carte du même nom, sinon celui où sont basés la plupart des navires du quartier au port d’attache connu. Une approximation, signalée sur le site${_}: un quartier compte souvent plusieurs ports. Les autres sources restent prioritaires et remplacent ces ports${_}; à relancer après elles.`,
    homePortsFromRegistrationStart: 'Rattacher aux quartiers',
    homePortsFromRegistrationResult: r =>
      `${r.placed}${_}navires rattachés au port de leur quartier, sur ${r.candidates}${_}sans meilleure source${_}; ${r.withoutPlace}${_}sans quartier au registre.`,
    homePortsFromRegistrationMatched: `Quartiers rattachés${_}:`,
    homePortsFromRegistrationUnmatched: `Quartiers sans port sur la carte (à ajouter aux alias)${_}:`,
    homePortsFromPortVisitsProgress: s =>
      `${s.done}/${s.total}${_}navires${_}: ${s.found}${_}trouvés sur Global Fishing Watch, ${s.placed}${_}rattachés à un port, ${s.withoutVisits}${_}avec trop peu d’escales, ${s.farFromPorts}${_}dans un port absent de la carte, ${s.failed}${_}en échec.`,
    homePortsFromPortVisitsUnknownPorts: `Ports les plus fréquentés absents de la carte${_}:`,
    homePortsFromPortVisitsNone: `Aucun navire français du registre de la flotte de l’UE n’est sans port d’attache${_}: importez d’abord le registre (Importer des navires, plus haut).`,
    auctionSalesFile: 'Ventes en criée',
    auctionSalesHelp: `Le classeur annuel de FranceAgriMer «${_}Ventes déclarées en halles à marée${_}» (BIL-MER-VENTES_HAM-Axx.xlsm), tel que téléchargé${_}: il remplace toutes les ventes en criée.`,
    auctionSalesResult: r =>
      `${r.year}${_}: ${r.auctions}${_}criées, ${r.matched.length}${_}rattachées à un port, ${r.seasonalSpecies}${_}espèces avec saisons.${
        r.unmatched.length > 0 ? ` Sans port${_}: ${r.unmatched.join(', ')}.` : ''
      }`,
    auctionMonthlySalesFile: 'Ventes mensuelles par criée',
    auctionMonthlySalesHelp: `La série VISIONet de FranceAgriMer «${_}Série mensuelle par espèce${_}» (SCR-MER-mensuel-Axx-yy.csv, sur data.gouv.fr), telle que téléchargée${_}: elle remplace toutes les ventes mensuelles, d’où viennent les saisons de chaque criée. Importez d’abord les ventes en criée.`,
    auctionMonthlySalesResult: r =>
      `De ${r.from} à ${r.to}${_}: ${r.auctions}${_}criées, ${r.matched.length}${_}rattachées à un port, ${r.species}${_}espèces.${
        r.unmatched.length > 0 ? ` Sans port${_}: ${r.unmatched.join(', ')}.` : ''
      }`,
    homePortsResult: r =>
      `${r.read}${_}lignes lues${_}: ${r.imported}${_}navires dans ${r.ports}${_}ports, ${r.withoutPort}${_}sans port, ${r.skipped}${_}ignorées.`,
    portReturnsResult: r =>
      `${r.read}${_}lignes lues${_}: ${r.imported}${_}navires dans ${r.ports}${_}ports, ${r.skipped}${_}ignorées.`,
    portReturnsTies: `Rentrés aussi souvent à deux ports, laissés de côté${_}:`,
    portPositionsResult: r =>
      `${r.read}${_}lignes lues${_}: ${r.updated}${_}ports placés, ${r.unknown}${_}ports inconnus, ${r.skipped}${_}ignorées.`,
    importResult: r =>
      `${r.read}${_}lignes lues${_}: ${r.created}${_}navires créés, ${r.updated}${_}complétés, ${r.unchanged}${_}déjà à jour, ${r.outOfFleet}${_}sortis de la flotte, ${r.skipped}${_}ignorés.`
  },
  stats: {
    pageTitle: 'Statistiques',
    title: 'Statistiques',
    backToQueue: '← File de relecture',
    period: 'Période',
    lastDays: days => (days === 365 ? 'Dernière année' : `${days}${_}derniers jours`),
    imageViews: 'Vues des photos',
    imageViewsElsewhere: (count, sites) =>
      `${count} sur ${sites} autre${sites > 1 ? 's' : ''} site${sites > 1 ? 's' : ''}`,
    apiCalls: 'Appels à l’API',
    apiCallsWithKey: count => `${count} avec une clé d’API`,
    activeKeys: 'Clés d’API actives',
    activeKeysHint: 'Utilisées sur la période / toutes les clés actives',
    photos: 'Photos publiées',
    vessels: count => `${count}${_}navires`,
    imageViewsPerDay: 'Vues des photos par jour',
    apiCallsPerDay: 'Appels à l’API par jour',
    vesselsAddedPerDay: total => `Navires ajoutés par jour (${total} au total, imports compris)`,
    imageSources: 'Sites qui affichent les photos',
    apiSources: 'Appels à l’API par site',
    apiKeys: 'Utilisation par clé d’API',
    noKeyCalls: 'Aucune requête avec une clé d’API pour l’instant.',
    noData: 'Rien de compté pour l’instant.',
    site: 'Site',
    count: 'Nombre',
    key: 'Clé',
    calls: 'Appels',
    lastUsed: 'Dernière utilisation',
    website: 'Pages d’Open Vessel Photos',
    portsWebsite: 'Pages de La Pêche française',
    bySite: 'Par site',
    bySiteHint: 'Pages affichées, et photos et appels à l’API des pages du site lui-même.',
    pageViews: 'Pages vues',
    pageViewsPerDay: 'Pages vues par jour',
    topPages: 'Pages les plus vues',
    page: 'Page',
    direct: 'Applications et scripts (sans référent)',
    other: 'Autres sites',
    note: `Compté sans donnée personnelle${_}: les images par le site qui les affiche (en-tête Referer), les appels à l’API par clé. Un navigateur garde une photo un jour${_}: elle est comptée au plus une fois par jour et par visiteur${_}; la dernière minute n’est pas encore comptée. Les pages vues sont envoyées par les pages elles-mêmes (chemin seul)${_}: les visiteurs qui bloquent les scripts et la plupart des robots ne sont pas comptés. Avant le comptage des pages vues, «${_}Pages d’Open Vessel Photos${_}» incluait celles de La Pêche française.`
  }
}
