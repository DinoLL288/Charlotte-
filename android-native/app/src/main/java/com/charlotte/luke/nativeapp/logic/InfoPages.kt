package com.charlotte.luke.nativeapp.logic

// About / Privacy / Terms (about.html, privacy.html, terms.html).
// These pages are static text — the app renders the site's own
// wording natively, in the same sections and order. Rules
// (rules.html) is different: a live shared list, so it lives in the
// data layer (Repository.rules) instead of here.

sealed interface InfoBlock {
    data class Heading(val text: String) : InfoBlock
    data class Paragraph(val text: String) : InfoBlock
    data class Callout(val text: String) : InfoBlock
    data class Bullets(val items: List<String>) : InfoBlock
}

data class InfoPage(
    val eyebrow: String,
    val title: String,
    val effective: String,
    val blocks: List<InfoBlock>,
)

val ABOUT_PAGE = InfoPage(
    eyebrow = "About our little site",
    title = "Charlotte and Luke Video Uploader",
    effective = "",
    blocks = listOf(
        InfoBlock.Paragraph("A small, private website that Charlotte and Luke use together. It keeps our notes, photos, plans, and memories in one quiet place, and lets us upload videos we make to YouTube as Unlisted so we can watch them together."),
        InfoBlock.Heading("What this app does"),
        InfoBlock.Paragraph("It is a personal, shared space for two people. Features include notes we leave for each other, a photo and video gallery, a shared calendar, little games and question nights, and a private, browser-encrypted safe for logins we both need. Nothing here is for the public: the site is protected by a sign-in, and there is no advertising or data selling."),
        InfoBlock.Heading("How it uses Google data"),
        InfoBlock.Paragraph("The only Google integration is optional and is used for the gallery:"),
        InfoBlock.Bullets(
            listOf(
                "Google Photos: when we choose to connect, the browser asks Google for permission to add photos to our shared Google Photos account and to read only the photos added through this website. Signing in once connects every device: the site keeps a lasting Google connection (a refresh token) encrypted on its server in Cloudflare, and our devices ask the site for a short-lived access token when they need one. The browser still uploads and retrieves photos directly with Google, and may keep a short-lived access token in this device's browser storage between visits. We can disconnect the shared connection from the gallery, or remove the site's access in Google Account settings. We store the Google media IDs and our album labels in Cloudflare so the website can find those app-created items again.",
                "YouTube: when we choose to upload a video, the browser asks Google for permission to upload to YouTube and read the uploaded video's details. The app uses that authorization to upload the video and confirm its YouTube details. We do not receive or store our Google password, and the temporary Google access token is not stored after the upload and verification request.",
            ),
        ),
        InfoBlock.Paragraph("Google Photos and YouTube data is used only to provide the visible gallery and video features, and its use follows the Google API Services User Data Policy, including the Limited Use requirements. Google may process photos and videos under its own terms and privacy policy."),
        InfoBlock.Heading("Privacy and terms"),
        InfoBlock.Paragraph("Read our Privacy Policy and Terms of Service for the full details of how information is handled."),
        InfoBlock.Paragraph("Charlotte & Luke · made with care"),
    ),
)

val PRIVACY_PAGE = InfoPage(
    eyebrow = "🔒 A clear note about our little site",
    title = "Privacy Policy",
    effective = "Effective 30 November 2026",
    blocks = listOf(
        InfoBlock.Paragraph("This policy explains how the Charlotte & Luke website handles information when we use it. It is a personal shared website, operated by its site owner, Luke."),
        InfoBlock.Callout("Please know: this website uses both private storage and a public GitHub repository. Some shared entries saved through the site may be readable by anyone on the internet. Please do not enter anything into the site that we need to keep confidential, with one exception: Our little safe, which is encrypted in the browser before it is saved."),
        InfoBlock.Heading("Information the site handles"),
        InfoBlock.Bullets(
            listOf(
                "Shared entries: notes, calendar events, quiet-day entries, memories, rules, profile data, and TikTok plans may be stored as files in the site's public GitHub repository. This means those saved files can be viewed by the public, and edits may remain in GitHub's version history.",
                "New gallery photos: originals are uploaded to the shared Google Photos account. The site stores Google Photos media IDs and our album, uploader, and upload-date details in Cloudflare's Durable Object. Temporary Google Photos media URLs are used to display photos and are not saved. Existing photos may remain in Backblaze B2 or the public GitHub repository.",
                "Shared Google Photos connection: when we connect our shared Google Photos account, the site stores an encrypted lasting connection (a Google refresh token) in Cloudflare so signing in once signs in every device. The site uses it only to mint short-lived access tokens for our gallery. It is never sent to the browser, never written to GitHub, and can be removed from the gallery's Disconnect button or by removing the site's access in Google Account settings.",
                "Question Night, presence, bathroom check-ins, settings, and video list: these records are stored by the site's Cloudflare application services and are used to provide the shared features.",
                "Whiteboard drawings: the strokes we draw on the shared whiteboard are stored in the site's Cloudflare database, so we can both see the same board. They are not saved as files in the public GitHub repository.",
                "Sign-in: the site uses a sign-in name and session cookie to keep the shared areas available to signed-in users. It may keep a selected profile name and preferences in the browser's local storage.",
            ),
        ),
        InfoBlock.Heading("Our little safe"),
        InfoBlock.Paragraph("Our little safe keeps the account names and passwords we choose to share. It is encrypted in the browser with a passphrase we pick together. The passphrase and the key made from it never leave the browser and are never sent to Cloudflare, GitHub, or anyone else. The site only stores an encrypted blob, which is scrambled with PBKDF2-SHA256 and AES-256-GCM before it is saved."),
        InfoBlock.Paragraph("Because the passphrase is never stored anywhere, it cannot be reset or recovered. If we forget it, the only option is to start the safe again with a new passphrase, which erases what was saved. Anyone using a device that is already signed in and who knows the passphrase can read the safe, so it is worth locking it and keeping the passphrase to ourselves. The safe page also requires the normal site sign-in."),
        InfoBlock.Paragraph("The safe's page code is served by this site. Someone who can change that code could change how the passphrase is handled, so the encryption protects the saved data at rest and in transit, not against a tampered website."),
        InfoBlock.Heading("Google Photos and YouTube"),
        InfoBlock.Paragraph("When we choose Connect our shared Google Photos, the browser asks for permission to add photos to the shared Google Photos account and read only photos created through this website. The website does not read the account's other Google Photos. Signing in once connects every device: the site stores an encrypted lasting connection (a Google refresh token) in Cloudflare, and our devices ask the site for a short-lived access token when they need one. The browser uploads and retrieves photos directly with Google, and may keep a short-lived access token in this device's browser storage between visits; it is cleared when it expires, when Google rejects it, or when the connection is reset. The lasting connection is never sent to the browser and never stored in GitHub. We can disconnect it from the gallery, or remove the site's access in Google Account settings. If Google can't reconnect on its own (for example, after signing out of the shared account in the browser), the gallery asks to connect again. We store the Google media IDs and our album labels so the website can find those app-created items again. We both see the same photos once the shared account is connected."),
        InfoBlock.Paragraph("Google Photos API data is used only to provide the visible gallery feature, and its use adheres to the Google API Services User Data Policy, including the Limited Use requirements. Google may process photos under its own terms and privacy policy. We can remove photos from the shared Google Photos account in Google Photos; the website may then show an unavailable item until its gallery record is removed."),
        InfoBlock.Paragraph("If we choose to upload a video, the browser asks us to authorize Google for YouTube upload and read access. The app uses that authorization to upload the video and confirm its YouTube details. We do not receive or store our Google password. The app does not store the temporary Google access token after the upload/verification request."),
        InfoBlock.Paragraph("Videos uploaded through the site are set to Unlisted. They are not intended to appear in YouTube search, but anyone who has a video's link can watch or share it. YouTube processes and hosts the video under its own terms and privacy policy. We store the video ID and related display details in the app."),
        InfoBlock.Paragraph("Google's access can be reviewed or removed from our Google Account security settings. Removing access prevents future authorized uploads until we authorize again."),
        InfoBlock.Heading("Service providers and external content"),
        InfoBlock.Paragraph("The site is hosted and operated using Cloudflare. It uses Google Photos for new gallery photo uploads, Backblaze B2 for older gallery files, and GitHub for source code and some shared records. YouTube/Google handles video uploads and playback. Spotify and TikTok links or embeds may connect to those services. Those providers process information under their own policies when we use their services."),
        InfoBlock.Heading("How information is used and kept"),
        InfoBlock.Paragraph("Information is used to run the features we choose to use together. The site is not designed to sell personal information or show advertising. Records remain in their storage until they are removed through the site or by the site owner. Removing or editing a file in GitHub may not remove earlier copies from the repository's history. Google Photos images, YouTube videos, and older B2 photos may also need to be deleted from their respective services separately."),
        InfoBlock.Heading("Contact and changes"),
        InfoBlock.Paragraph("For a privacy question or a request about information on this site, contact the site owner using the support contact shown in the site's Google OAuth app information. This policy may be updated if the site's features or storage change; the effective date above will be updated when that happens."),
    ),
)

val TERMS_PAGE = InfoPage(
    eyebrow = "💙 A few kind ground rules",
    title = "Terms of Service",
    effective = "Effective 1 November 2026",
    blocks = listOf(
        InfoBlock.Paragraph("These terms cover use of the Charlotte & Luke website, a personal shared website for the features its members choose to use together."),
        InfoBlock.Heading("Using the site"),
        InfoBlock.Paragraph("Use the site respectfully and only for lawful purposes. Keep sign-in details private, and do not try to access, disrupt, or change another person's account or information without permission. The site owner may update, pause, or remove features as needed."),
        InfoBlock.Heading("What we add"),
        InfoBlock.Paragraph("We are responsible for the photos, text, links, and other material we submit. Only upload or share material we have the right to use and that we are comfortable storing with the services described in the Privacy Policy."),
        InfoBlock.Callout("Visibility matters: some shared entries saved by the site are kept in a public GitHub repository. Gallery images are in a private bucket. Videos uploaded to YouTube are Unlisted, which means anyone with the link may view them. Check the Privacy Policy before adding anything personal."),
        InfoBlock.Heading("YouTube and other services"),
        InfoBlock.Paragraph("YouTube uploads are handled by Google/YouTube and must follow their terms and community rules. We choose the Unlisted setting in this app, but that is not the same as private. Spotify, TikTok, GitHub, Cloudflare, Backblaze, Google, and other linked services are operated by their respective providers and may have separate terms."),
        InfoBlock.Heading("Availability"),
        InfoBlock.Paragraph("This is a personal project provided as-is. Features may change or be unavailable, and we do not promise uninterrupted access or permanent retention. To the extent allowed by applicable law, the site owner is not responsible for losses caused by service interruptions or third-party services. Nothing in these terms excludes rights or remedies that cannot legally be excluded."),
        InfoBlock.Heading("Updates and contact"),
        InfoBlock.Paragraph("These terms may be updated when the site changes. Continued use after a posted update means the updated terms apply to future use. For questions, contact the site owner using the support contact shown in the site's Google OAuth app information."),
    ),
)
