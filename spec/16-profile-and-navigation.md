# 16 Profile and navigation

Status: Approved (PR-09 implementation updated; device visual acceptance pending)

A small profile (name and photo) sits at the bottom of the chat menu, next to the way into
Settings. The chat header keeps only what I use while logging. These requirements govern
navigation where they overlap [04 Settings](04-settings.md), [13 My Foods](13-my-foods.md),
and [14 Chat interaction](14-chat-interaction.md).

## Chat header

- PR-01 The chat header has the three-dot chat menu on the left, the Ahaarly wordmark in
  the centre, and on the right the Food log icon (plate, [26](26-food-log.md) FL-01)
  followed by the My Foods icon. Settings is not in the header. The
  AI setup shortcuts in the empty chat and in key errors stay as they are (DC-08).

## Menu footer

- PR-02 The chat menu (spec 14) has a footer pinned to its bottom edge. Only the conversation
  list and search results scroll above it; the footer and top controls do not scroll (MN-04).
- PR-03 The footer shows my profile on the left: a 40dp round avatar and my name. The
  avatar is my photo, or else my initials on `primaryTint`, or else a person icon when no
  name is set. With no name set, the text reads **Add your name**. Tapping the avatar or
  name opens **Profile**.
- PR-04 A Settings (gear) icon button sits on the right of the footer, with a 48dp touch
  target. It opens Settings and closes the menu.
- PR-09 **The footer lines up with the menu above it**, as in the UI preview. The menu
  uses one 16dp start and end inset for everything: the menu actions, the chat rows and
  the footer. The avatar is centred in the same 40dp leading slot as the icons above;
  the name starts on the shared text column. The gear is centred within its 48dp
  touch target at the trailing edge rather than pushed against the content boundary. The footer row is at least 64dp high
  (64dp at the default font size, grows if accessibility text requires it), with the
  avatar, the name and the gear all centred on one horizontal line; the name is one line
  in `labelLarge`, ellipsized, with 12dp between the avatar and the name. The system
  navigation bar inset is added below the row, never inside it, so the row does not sit
  off-centre on phones with gesture navigation. *(Observed: the avatar, name and gear sit
  at different insets from the rows above and look unaligned.)*

## Profile page

- PR-05 **Profile** is a full page with a Back header. From the top: the photo (large
  round avatar) with the text actions **Change photo** and, when a photo is set,
  **Remove photo**; then
  **Name**, a single-line optional field; **Email address**, a read-only and copyable
  field with the currently signed-in Google address; then the About me fields (HX-05), including the Food preferences group (MP-01..04).
  Derive the email from the authenticated session.
- PR-06 **Change photo** uses the system photo picker, so no storage permission is
  needed. The app crops the picked image to a centred square, scales it to at most
  512 px, and stores it as a JPEG in app-private storage, replacing any previous photo.
  Photo retention (ST-10) does not apply to it.
- PR-07 Name, photo, and About me are stored on the device. They are included in backups
  (spec 09). Name and photo are never sent to Claude, never logged, and never written to
  Health Connect. About me reaches Claude only as described in HX-05.
- PR-08 Settings no longer has an About me row; About me lives on the Profile page.
- PR-10 **Aligned dropdown fields.** Use the shared form dropdown for single-choice
  Profile fields, including Sex and Goal (HX-05). The field is the touch target and is
  at least 48dp high. A decorative 20dp down chevron is centered vertically, with 12dp
  between its icon box and the field's trailing border. Reserve space for the chevron
  so selected values stay clear of it at larger text sizes. An optional field offers
  **Optional** to clear its selected value.

## Acceptance

- Open the menu: the footer and top controls stay put while only the conversation list
  and search results scroll; the gear opens
  Settings; the avatar opens Profile.
- Set a name and pick a photo, restart the app, and check the footer shows both. Remove
  the photo and check the initials appear. Clear the name and check **Add your name**.
- Copy the address from Profile, then save a different name and check the address
  still comes from the active session.
- Open the Profile dropdowns. Check that their chevrons line up and that selecting
  **Optional** clears a choice.
- Send a chat message and confirm the request carries About me but not the name or photo.
