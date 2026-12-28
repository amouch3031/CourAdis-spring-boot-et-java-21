// Google Identity Services. Le formulaire conserve la protection CSRF de Spring.
const googleForm = document.querySelector('form.google');
if (googleForm) {
    const etat = googleForm.querySelector('[role="status"]');
    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.onerror = () => { etat.textContent = 'Google est inaccessible pour le moment.'; };
    script.onload = () => {
        const cible = googleForm.querySelector('[data-google]');
        google.accounts.id.initialize({
            client_id: googleForm.dataset.client,
            nonce: googleForm.dataset.nonce,
            auto_select: false,
            callback: ({credential}) => {
                googleForm.elements.credential.value = credential;
                googleForm.elements.role.value = document.querySelector('input[name="role"]:checked')?.value || 'student';
                googleForm.requestSubmit();
            }
        });
        google.accounts.id.renderButton(cible, {theme:'outline', size:'large', text:'continue_with',
            width: Math.min(365, cible.clientWidth), locale:'fr'});
        etat.hidden = true;
    };
    document.head.append(script);
}

// Navigation au clavier et tiroir des petits écrans.
const menu = document.querySelector('[data-menu]');
const panneau = document.querySelector('#menu');
const compte = document.querySelector('.compte');
const espace = document.querySelector('.espace');
const mobile = matchMedia('(max-width: 960px)');

function ouvrirMenu(ouvert) {
    if (!menu) return;
    document.body.classList.toggle('ouvert', ouvert);
    menu.setAttribute('aria-expanded', String(ouvert));
    espace.inert = ouvert;
    document.querySelector('.evitement').inert = ouvert;
    if (ouvert) {
        panneau.querySelector('[data-fermer]').focus();
    } else if (mobile.matches) {
        menu.focus();
    } else {
        document.querySelector('.entete a.choisi')?.focus();
    }
}
menu?.addEventListener('click', () => ouvrirMenu(true));
panneau?.addEventListener('keydown', e => {
    if (!espace.inert || e.key !== 'Tab') return;
    const premier = panneau.querySelector('.marque');
    const dernier = panneau.querySelector('.sortie');
    if (e.shiftKey && e.target === premier || !e.shiftKey && e.target === dernier) {
        e.preventDefault();
        (e.shiftKey ? dernier : premier).focus();
    }
});
document.querySelectorAll('[data-fermer]').forEach(el => el.addEventListener('click', () => ouvrirMenu(false)));
mobile.addEventListener('change', () => {
    if (espace?.inert) ouvrirMenu(false);
});
document.addEventListener('keydown', e => {
    if (e.key !== 'Escape') return;
    if (espace?.inert) ouvrirMenu(false);
    if (compte?.open) {
        compte.open = false;
        compte.querySelector('summary').focus();
    }
});
function fermerCompte(e) {
    if (compte?.open && !compte.contains(e.target)) compte.open = false;
}
document.addEventListener('click', fermerCompte);
document.addEventListener('focusin', fermerCompte);
document.querySelectorAll('nav a.choisi, nav a.actif').forEach(el => el.setAttribute('aria-current', 'page'));

// Les raccourcis en bas d’écran utilisent les mêmes liens que le menu principal.
document.querySelectorAll('.entete .navigation [data-court]').forEach(lien => {
    const libelle = document.createElement('span');
    libelle.className = 'abrege';
    libelle.textContent = lien.dataset.court;
    lien.after(libelle);
    lien.className = 'long';
});
document.querySelector('[data-effacer]')?.addEventListener('click', e => e.currentTarget.closest('.notice').remove());

document.querySelector('[data-retour]')?.addEventListener('click', e => {
    if (document.referrer && new URL(document.referrer).origin === location.origin && history.length > 1) {
        e.preventDefault();
        history.back();
    }
});
document.querySelectorAll('[data-voir]').forEach(bouton => {
    const champ = document.getElementById(bouton.getAttribute('aria-controls'));
    bouton.addEventListener('click', () => {
        const afficher = champ.type === 'password';
        champ.type = afficher ? 'text' : 'password';
        bouton.setAttribute('aria-pressed', String(afficher));
        bouton.querySelector('use').setAttribute('href', afficher ? '/icons.svg#eyeoff' : '/icons.svg#eye');
    });
});

// Aide à la saisie. Les règles de validation restent celles des formulaires et du serveur.
const erreurEmail = document.getElementById('erreur-email');
if (erreurEmail) {
    const email = erreurEmail.closest('form').elements.email;
    const adresseUtilisee = email.defaultValue.trim().toLowerCase();
    email.addEventListener('input', () => {
        const identique = email.value.trim().toLowerCase() === adresseUtilisee;
        erreurEmail.hidden = !identique;
        email.setAttribute('aria-invalid', String(identique));
        if (identique) email.setAttribute('aria-describedby', erreurEmail.id);
        else email.removeAttribute('aria-describedby');
    });
}

const confirmation = document.querySelector('input[name="confirmation"]');
if (confirmation) {
    const nouveau = confirmation.form.elements.password;
    const aide = document.getElementById('accord');
    const verifier = () => {
        aide.textContent = confirmation.value && confirmation.value !== nouveau.value
            ? 'Les deux mots de passe sont différents.' : '';
    };
    confirmation.addEventListener('blur', verifier);
    for (const champ of [nouveau, confirmation]) {
        champ.addEventListener('input', () => {
            if (aide.textContent || confirmation.value.length >= nouveau.value.length) verifier();
        });
    }
}

// Les deux vues utilisent les dates et les liens fournis par le serveur.
const calendrier = document.querySelector('.calendrier');
if (calendrier) {
    const zone = calendrier.closest('.agenda');
    const jours = [...calendrier.querySelectorAll('a')];
    const bouton = zone.querySelector('[data-mois]');
    const fleches = zone.querySelectorAll('.actions a');
    const actuel = calendrier.querySelector('.actuel:not(.inactif)');
    let position = jours.indexOf(actuel || calendrier.querySelector('a:not(.inactif)'));
    let semaine = Boolean(actuel);

    function afficherAgenda() {
        zone.classList.toggle('hebdo', semaine);
        jours.forEach((jour, index) => {
            jour.hidden = semaine && Math.floor(index / 7) !== Math.floor(position / 7);
            jour.tabIndex = index === position ? 0 : -1;
        });
        bouton.hidden = false;
        bouton.setAttribute('aria-expanded', String(!semaine));
        bouton.querySelector('span').textContent = semaine ? 'Mois entier' : 'Semaine';
        const prec = semaine && position >= 7;
        const suiv = semaine && position < jours.length - 7;
        fleches[0].setAttribute('aria-label', prec ? 'Semaine précédente' : 'Mois précédent');
        fleches[1].setAttribute('aria-label', suiv ? 'Semaine suivante' : 'Mois suivant');
    }
    afficherAgenda();
    bouton.addEventListener('click', () => {
        semaine = !semaine;
        afficherAgenda();
    });
    fleches.forEach((a,i) => a.addEventListener('click', e => {
        const cible = position + (i === 0 ? -7 : 7);
        if (semaine && jours[cible] && !e.ctrlKey && !e.metaKey && !e.shiftKey) {
            e.preventDefault();
            position = cible;
            afficherAgenda();
        }
    }));
    zone.querySelector('.aujourdhui').addEventListener('click', e => {
        if (!actuel || e.ctrlKey || e.metaKey || e.shiftKey) return;
        e.preventDefault();
        position = jours.indexOf(actuel);
        afficherAgenda();
        actuel.focus();
    });
    calendrier.addEventListener('focusin', e => {
        if (!e.target.matches('a')) return;
        jours[position].tabIndex = -1;
        position = jours.indexOf(e.target);
        e.target.tabIndex = 0;
    });
    calendrier.addEventListener('keydown', e => {
        if (e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return;
        const delta = {ArrowLeft:-1, ArrowRight:1, ArrowUp:-7, ArrowDown:7,
            Home:-(position % 7), End:6 - position % 7}[e.key];
        if (delta === undefined) return;
        e.preventDefault();
        if (jours[position + delta]) {
            position += delta;
            afficherAgenda();
            jours[position].focus();
        }
    });
}

// Mettre à jour le récapitulatif sans envoyer de demande de réservation.
const reservation = document.querySelector('.reservation');
if (reservation) {
    function resumer() {
        const option = reservation.querySelector('.option input:checked')?.closest('label');
        reservation.querySelector('[data-matiere]').textContent =
            reservation.elements.matiere.selectedOptions[0]?.textContent || 'Aucune matière';
        reservation.querySelector('[data-date]').textContent = option?.querySelector('b').textContent || 'À choisir';
        reservation.querySelector('[data-heure]').textContent = option?.querySelector('small').textContent || '—';
    }
    reservation.addEventListener('change', resumer);
    window.addEventListener('pageshow', resumer);
    resumer();
}

const type = document.querySelector('#type-depot');
function changerType() {
    const evaluation = type.value === 'evaluation';
    document.querySelector('#note').hidden = !evaluation;
    // Une note invalide masquée ne doit pas empêcher l’envoi d’un exercice.
    type.form.elements.note.disabled = !evaluation;
    type.form.elements.note.required = evaluation;
    type.form.elements.fichier.required = !evaluation;
    document.querySelector('#aide-fichier').hidden = !evaluation;
}
if (type) {
    type.addEventListener('change', changerType);
    changerType();
}

// Renvoyer le bouton d’origine pour conserver son nom et sa valeur (confirmer / annuler).
const dialogue = document.querySelector('#confirmation');
let valide = null;
function confirmer(form, bouton) {
    const texte = form.dataset.confirmer;
    const suite = () => {
        valide = form;
        form.requestSubmit(bouton || undefined);
        valide = null;
    };
    if (!dialogue?.showModal) {
        if (window.confirm(texte)) suite();
        return;
    }
    dialogue.querySelector('#question').textContent = texte;
    const precision = dialogue.querySelector('#precision');
    precision.textContent = form.dataset.precision || '';
    if (form.matches('.reservation')) {
        const matiere = form.elements.matiere.selectedOptions[0].textContent;
        const professeur = form.querySelector('.personne h2').textContent;
        const plage = form.querySelector('.option input:checked').closest('label');
        const jour = plage.querySelector('b').textContent;
        const horaire = plage.querySelector('small').textContent;
        const resume = document.createElement('strong');
        resume.textContent = [matiere, professeur, jour, horaire].join(' · ');
        precision.prepend(resume);
    }
    const oui = dialogue.querySelector('[value=oui]');
    oui.textContent = form.dataset.validation || (bouton?.classList.contains('danger') ? bouton.textContent.trim() : 'Confirmer');
    oui.classList.toggle('alerte', bouton?.classList.contains('danger'));
    dialogue.returnValue = '';
    dialogue.addEventListener('close', () => {
        if (dialogue.returnValue === 'oui') suite();
    }, {once:true});
    dialogue.showModal();
}
document.addEventListener('submit', e => {
    const form = e.target;
    if (form.method === 'dialog') return;
    if (form.hasAttribute('aria-busy')) {
        e.preventDefault();
    } else if (form.dataset.confirmer && valide !== form) {
        e.preventDefault();
        confirmer(form, e.submitter);
    } else {
        form.setAttribute('aria-busy','true');
        e.submitter?.setAttribute('aria-busy','true');
    }
});
window.addEventListener('pageshow', () => {
    document.querySelectorAll('[aria-busy]').forEach(el => el.removeAttribute('aria-busy'));
    if (type) changerType();
    if (espace?.inert) ouvrirMenu(false);
    if (compte) compte.open = false;
});

// Les listes restent consultables en entier sans JavaScript.
function paginer(liste) {
    const taille = Number(liste.dataset.liste) || 10;
    const lignes = Array.from(liste.children);
    if (lignes.length <= taille) return;
    const modifie = lignes.findIndex(el => el.hasAttribute('data-modifie'));
    let page = modifie < 0 ? 0 : Math.floor(modifie / taille);
    const pages = Math.ceil(lignes.length / taille);
    const nav = document.createElement('nav');
    nav.className = 'pagination';
    nav.setAttribute('aria-label', 'Pages de la liste');
    const compteur = document.createElement('span');
    compteur.setAttribute('aria-live','polite');
    function bouton(texte, direction) {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'secondaire';
        b.textContent = texte;
        b.addEventListener('click', () => {
            page += direction;
            afficher();
            liste.tabIndex = -1;
            liste.focus({preventScroll:true});
            liste.scrollIntoView({block:'start'});
        });
        return b;
    }
    const precedent = bouton('Précédent',-1);
    const suivant = bouton('Suivant',1);
    nav.append(precedent,compteur,suivant);
    const parent = liste.closest('table') || liste;
    parent.after(nav);
    function afficher() {
        lignes.forEach((el,i) => el.hidden = Math.floor(i / taille) !== page);
        precedent.disabled = page === 0;
        suivant.disabled = page === pages - 1;
        compteur.textContent = (page + 1) + ' / ' + pages;
    }
    afficher();
}
document.querySelectorAll('[data-liste]').forEach(paginer);

if (location.hash === '#cours-pdf') {
    const depot = document.getElementById('cours-pdf');
    if (depot) depot.open = true;
}

// Ne jamais remplacer un formulaire en cours de rédaction chez le professeur.
const suiviEleve = document.querySelector('[data-suivi]');
if (suiviEleve) {
    let derniereActivite = Date.now();
    let enCours = false;
    for (const action of ['pointerdown', 'keydown', 'scroll']) {
        document.addEventListener(action, () => derniereActivite = Date.now(), {passive:true});
    }
    async function actualiserSuivi() {
        if (document.hidden || enCours || Date.now() - derniereActivite > 300000) return;
        enCours = true;
        try {
            const reponse = await fetch(location.href, {cache:'no-store', redirect:'error'});
            if (!reponse.ok) return;
            const page = new DOMParser().parseFromString(await reponse.text(), 'text/html');
            if (suiviEleve.matches('.atelier') && !document.querySelector('dialog[open]') &&
                page.querySelector('.resume-cours .etat')?.className !== document.querySelector('.resume-cours .etat')?.className) {
                location.reload();
                return;
            }
            const prochain = page.querySelector('[data-suivi]');
            if (!prochain || prochain.dataset.suivi !== suiviEleve.dataset.suivi) return;
            for (const selecteur of ['.documents', '.cahiers', '#compte-rendu', '.cloche']) {
                const actuel = document.querySelector(selecteur);
                const nouveau = page.querySelector(selecteur);
                if (!actuel || !nouveau || actuel.contains(document.activeElement)) continue;
                if (actuel.textContent === nouveau.textContent &&
                    [...actuel.querySelectorAll('a')].map(a => a.href).join() ===
                    [...nouveau.querySelectorAll('a')].map(a => a.href).join()) continue;
                if (actuel.nextElementSibling?.matches('.pagination')) actuel.nextElementSibling.remove();
                actuel.replaceWith(nouveau);
                if (nouveau.matches('[data-liste]')) paginer(nouveau);
            }
        } catch {
            // Conserver la page en cas de coupure ou de session expirée.
        } finally {
            enCours = false;
        }
    }
    setInterval(actualiserSuivi, 12000);
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) {
            derniereActivite = Date.now();
            actualiserSuivi();
        }
    });
}
