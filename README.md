# iOS 27 Status Bar (LSPosed)

Module LSPosed (portée : `com.android.systemui`) qui remplace les icônes de signal, Wi-Fi et batterie
par des versions dessinées façon iOS 27. La batterie utilise le vrai niveau / l'état de charge.

1. Lancer le workflow **Build APK** (onglet Actions), télécharger l'artefact, installer l'APK.
2. Activer le module dans LSPosed, cocher *Interface système*, redémarrer SystemUI.
3. Journaux LSPosed : les lignes `[iOS27] res=...` listent les noms d'icônes réellement utilisés par One UI
   (sert à ajouter Bluetooth, mode avion, etc.).
