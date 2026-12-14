# Source distribution

## GitHub

1. Create an empty public GitHub repository named `AviatorHashScanner` (do not initialize it with a README, license, or `.gitignore`, because these are already included here).
2. From this project root, initialize Git and push the source:

```bash
git init
git add .
git commit -m "Initial public source release"
git branch -M main
git remote add origin https://github.com/YOUR_GITHUB_USERNAME/AviatorHashScanner.git
git push -u origin main
```

Replace `YOUR_GITHUB_USERNAME` with your GitHub username and use the exact repository URL GitHub gives you.

## SourceForge import from GitHub

1. Create a SourceForge project.
2. Open its Git repository/import or code-import settings.
3. Choose the GitHub import option and provide the public GitHub repository URL.
4. Start the import and verify that the default branch, tags, README, and LICENSE appear correctly.
5. Keep GitHub as the canonical source repository if that is where you plan to make changes; repeat/schedule the SourceForge import or mirror sync according to SourceForge's current options.

SourceForge's UI labels and import options can change. If an automatic import is unavailable, add SourceForge as a second Git remote and push to the Git URL shown in your SourceForge project:

```bash
git remote add sourceforge YOUR_SOURCEFORGE_GIT_URL
 git push -u sourceforge main
```

Use the exact Git URL displayed by SourceForge; do not guess it.
