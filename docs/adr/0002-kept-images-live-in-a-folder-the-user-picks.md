# Kept images live in a folder the user picks

Images the user keeps are ordinary files in one folder on the phone, which the user picks once. The list of collections is
a file in the same folder. The user can see, copy and delete the images with any app, and both images and collections
survive an uninstall: after a reinstall, picking the folder again brings everything back.

## Considered Options

- **The app's private storage**: no setup, and no other app could break a collection. But everything is lost on uninstall,
  and the user cannot manage the files.
- **The phone's gallery, through MediaStore**: no setup either. But after a reinstall the app no longer owns the files and
  needs permission to read them, and the collections would need a separate way to survive.

## Consequences

- Files can be deleted, renamed or added outside the app at any time. The folder is the truth, and the app follows it.
- A folder that cannot be reached is not an empty folder. The app must then change nothing and ask for the folder again.
- Gallery apps show the images, and a photo app set to back up that folder will upload them.
