// The setup program of Apollo OTT Add: copies the program to Program Files, makes a Start menu
// shortcut and an entry in "Installed apps", and takes all of that away again with /uninstall.
// English only. Like the program itself, it is built with the compiler Windows ships.
//
//   ApolloOttAddSetup.exe             the window
//   ApolloOttAddSetup.exe /silent     installs without a window
//   Uninstall.exe /uninstall [/silent]
using System;
using System.ComponentModel;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Security.Principal;
using System.Windows.Forms;
using Microsoft.Win32;

[assembly: AssemblyTitle("Apollo OTT Add Setup")]
[assembly: AssemblyProduct("Apollo OTT Add")]
[assembly: AssemblyVersion("1.0.0.0")]
[assembly: AssemblyFileVersion("1.0.0.0")]

namespace ApolloOttAddSetup
{
    static class Setup
    {
        public const string Name = "Apollo OTT Add";
        public const string Version = "1.0.0";
        const string Program = "ApolloOttAdd.exe";
        const string Uninstaller = "Uninstall.exe";
        const string Key = @"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\ApolloOttAdd";

        public static string Folder
        {
            get
            {
                string root = Environment.GetEnvironmentVariable("ProgramW6432");
                if (string.IsNullOrEmpty(root))
                    root = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
                return Path.Combine(root, Name);
            }
        }

        static string StartShortcut
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonPrograms), Name + ".lnk"); }
        }

        static string DesktopShortcut
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonDesktopDirectory), Name + ".lnk"); }
        }

        [STAThread]
        static int Main(string[] args)
        {
            bool silent = false, uninstall = false;
            foreach (string arg in args)
            {
                if (string.Equals(arg, "/silent", StringComparison.OrdinalIgnoreCase)) silent = true;
                if (string.Equals(arg, "/uninstall", StringComparison.OrdinalIgnoreCase)) uninstall = true;
            }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);

            if (!IsAdmin())
            {
                try
                {
                    var again = new ProcessStartInfo(Application.ExecutablePath, string.Join(" ", args));
                    again.UseShellExecute = true;
                    again.Verb = "runas";
                    using (Process elevated = Process.Start(again))
                    {
                        if (!silent) return 0;
                        elevated.WaitForExit();
                        return elevated.ExitCode;
                    }
                }
                catch (Win32Exception)
                {
                    if (!silent)
                        MessageBox.Show("Setup needs administrator rights.", Name + " Setup",
                            MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    return 1;
                }
            }

            try
            {
                if (uninstall)
                {
                    if (!silent && MessageBox.Show("Remove " + Name + " from this PC?\n\n"
                            + "The sites it added stay in Apollo's app list. To take them out, "
                            + "untick them in the program before removing it.", Name,
                            MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes)
                        return 0;
                    Uninstall();
                    if (!silent)
                        MessageBox.Show(Name + " has been removed.", Name, MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }
                if (silent)
                {
                    Install(false);
                    return 0;
                }
            }
            catch (Exception e)
            {
                if (!silent)
                    MessageBox.Show("It failed: " + e.Message, Name + " Setup", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return 2;
            }
            Application.Run(new SetupWindow());
            return 0;
        }

        static bool IsAdmin()
        {
            using (WindowsIdentity me = WindowsIdentity.GetCurrent())
                return new WindowsPrincipal(me).IsInRole(WindowsBuiltInRole.Administrator);
        }

        public static string ProgramPath { get { return Path.Combine(Folder, Program); } }

        public static void Install(bool desktop)
        {
            Directory.CreateDirectory(Folder);
            using (Stream packed = Assembly.GetExecutingAssembly().GetManifestResourceStream(Program))
            using (Stream file = File.Create(ProgramPath))
                packed.CopyTo(file);

            // This same program, kept beside it, is what takes it away again.
            string uninstaller = Path.Combine(Folder, Uninstaller);
            if (!string.Equals(Path.GetFullPath(Application.ExecutablePath), uninstaller, StringComparison.OrdinalIgnoreCase))
                File.Copy(Application.ExecutablePath, uninstaller, true);

            Shortcut(StartShortcut);
            if (desktop) Shortcut(DesktopShortcut);

            using (RegistryKey machine = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, RegistryView.Registry64))
            using (RegistryKey key = machine.CreateSubKey(Key))
            {
                key.SetValue("DisplayName", Name);
                key.SetValue("DisplayVersion", Version);
                key.SetValue("Publisher", "nautymac");
                key.SetValue("InstallLocation", Folder);
                key.SetValue("DisplayIcon", ProgramPath);
                key.SetValue("UninstallString", "\"" + uninstaller + "\" /uninstall");
                key.SetValue("QuietUninstallString", "\"" + uninstaller + "\" /uninstall /silent");
                key.SetValue("NoModify", 1, RegistryValueKind.DWord);
                key.SetValue("NoRepair", 1, RegistryValueKind.DWord);
                long size = new FileInfo(ProgramPath).Length + new FileInfo(uninstaller).Length;
                key.SetValue("EstimatedSize", (int)(size / 1024), RegistryValueKind.DWord);
            }
        }

        static void Shortcut(string path)
        {
            Type shellType = Type.GetTypeFromProgID("WScript.Shell");
            dynamic shell = Activator.CreateInstance(shellType);
            dynamic link = shell.CreateShortcut(path);
            link.TargetPath = ProgramPath;
            link.WorkingDirectory = Folder;
            link.Description = "Adds streaming sites to the app list of Apollo or Sunshine";
            link.Save();
        }

        static void Uninstall()
        {
            foreach (string link in new[] { StartShortcut, DesktopShortcut })
                if (File.Exists(link)) File.Delete(link);
            using (RegistryKey machine = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, RegistryView.Registry64))
                machine.DeleteSubKeyTree(Key, false);

            // The windows the program remembers, for this user.
            string notes = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ApolloOttAdd");
            if (Directory.Exists(notes)) Directory.Delete(notes, true);

            string folder = Folder;
            if (!Directory.Exists(folder)) return;
            string program = Path.Combine(folder, Program);
            if (File.Exists(program)) File.Delete(program);
            // A running program cannot delete itself: the folder goes a moment after this ends.
            var later = new ProcessStartInfo("cmd.exe",
                "/c ping -n 3 127.0.0.1 >nul & rmdir /s /q \"" + folder + "\"");
            later.CreateNoWindow = true;
            later.UseShellExecute = false;
            later.WorkingDirectory = Path.GetTempPath();
            Process.Start(later);
        }
    }

    sealed class SetupWindow : Form
    {
        readonly CheckBox desktop = new CheckBox();
        readonly CheckBox start = new CheckBox();
        readonly Button install = new Button();
        readonly Button cancel = new Button();
        readonly Label status = new Label();
        float scale = 1f;
        bool done;

        int S(int length) { return (int)Math.Round(length * scale); }

        public SetupWindow()
        {
            Text = Setup.Name + " Setup";
            Font = new Font("Segoe UI", 10f);
            AutoScaleMode = AutoScaleMode.None;
            using (Graphics g = CreateGraphics()) scale = g.DpiX / 96f;
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            StartPosition = FormStartPosition.CenterScreen;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            ClientSize = new Size(S(520), S(330));
            Padding = new Padding(S(20));

            var page = new TableLayoutPanel();
            page.Dock = DockStyle.Fill;
            page.ColumnCount = 1;
            page.RowCount = 7;
            for (int i = 0; i < 7; i++)
                page.RowStyles.Add(i == 5 ? new RowStyle(SizeType.Percent, 100f) : new RowStyle(SizeType.AutoSize));
            Controls.Add(page);

            var heading = new Label();
            heading.Text = "Install " + Setup.Name + " " + Setup.Version;
            heading.Font = new Font(Font.FontFamily, 14f, FontStyle.Bold);
            heading.AutoSize = true;
            heading.Margin = new Padding(0, 0, 0, S(8));
            page.Controls.Add(heading, 0, 0);

            var about = new Label();
            about.Text = "Adds Netflix, YouTube and other streaming sites to the app list of Apollo "
                + "or Sunshine, so that Lumelight or Moonlight shows them as apps.";
            about.AutoSize = true;
            about.MaximumSize = new Size(S(480), 0);
            about.Margin = new Padding(0, 0, 0, S(6));
            page.Controls.Add(about, 0, 1);

            var where = new Label();
            where.Text = "It is installed in " + Setup.Folder;
            where.AutoSize = true;
            where.MaximumSize = new Size(S(480), 0);
            where.ForeColor = SystemColors.GrayText;
            where.Margin = new Padding(0, 0, 0, S(14));
            page.Controls.Add(where, 0, 2);

            desktop.Text = "Put a shortcut on the desktop";
            desktop.AutoSize = true;
            desktop.Margin = new Padding(0, 0, 0, S(4));
            page.Controls.Add(desktop, 0, 3);

            start.Text = "Start " + Setup.Name + " when setup is done";
            start.Checked = true;
            start.AutoSize = true;
            start.Margin = new Padding(0, 0, 0, S(10));
            page.Controls.Add(start, 0, 4);

            status.AutoSize = true;
            status.MaximumSize = new Size(S(480), 0);
            page.Controls.Add(status, 0, 5);

            var buttons = new FlowLayoutPanel();
            buttons.FlowDirection = FlowDirection.RightToLeft;
            buttons.AutoSize = true;
            buttons.Dock = DockStyle.Fill;
            buttons.Margin = new Padding(0);
            cancel.Text = "Cancel";
            cancel.AutoSize = true;
            cancel.MinimumSize = new Size(S(100), S(34));
            cancel.Click += delegate { Close(); };
            install.Text = "Install";
            install.AutoSize = true;
            install.MinimumSize = new Size(S(100), S(34));
            install.Click += delegate { Go(); };
            buttons.Controls.Add(cancel);
            buttons.Controls.Add(install);
            page.Controls.Add(buttons, 0, 6);
            AcceptButton = install;
            CancelButton = cancel;
        }

        void Go()
        {
            if (done)
            {
                if (start.Checked) Process.Start(Setup.ProgramPath);
                Close();
                return;
            }
            try
            {
                Cursor = Cursors.WaitCursor;
                Setup.Install(desktop.Checked);
                done = true;
                status.Text = Setup.Name + " is installed. It is in the Start menu.";
                desktop.Enabled = false;
                install.Text = "Finish";
                cancel.Visible = false;
            }
            catch (IOException e)
            {
                status.Text = "It failed: " + e.Message + " Close " + Setup.Name + " if it is open, and try again.";
            }
            catch (Exception e)
            {
                status.Text = "It failed: " + e.Message;
            }
            finally
            {
                Cursor = Cursors.Default;
            }
        }
    }
}
