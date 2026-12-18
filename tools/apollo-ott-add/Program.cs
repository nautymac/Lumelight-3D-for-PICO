// Apollo OTT Add: puts streaming sites (Netflix, YouTube, ...) in the app list of Apollo or
// Sunshine on this PC, so that a Moonlight client such as Lumelight shows them as apps.
//
// Each entry it writes runs ott-open.ps1, which opens the site in an Edge app window in full
// screen. Entries that somebody made by hand are left alone, also when they carry the same name.
//
// Written for the C# 5 compiler that every Windows has (see build.ps1), so the program needs
// nothing installed: no string interpolation, no "?." and the like.
using System;
using System.Collections;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Drawing.Text;
using System.Globalization;
using System.IO;
using System.Reflection;
using System.Security.Principal;
using System.ServiceProcess;
using System.Text;
using System.Text.RegularExpressions;
using System.Web.Script.Serialization;
using System.Windows.Forms;

[assembly: AssemblyTitle("Apollo OTT Add")]
[assembly: AssemblyProduct("Apollo OTT Add")]
[assembly: AssemblyVersion("1.0.0.0")]
[assembly: AssemblyFileVersion("1.0.0.0")]

namespace ApolloOttAdd
{
    /// <summary>One streaming site the program can add.</summary>
    sealed class OttSite
    {
        public readonly string Id, Name, Url;
        public readonly Color Tint;

        public OttSite(string id, string name, string url, int tint)
        {
            Id = id; Name = name; Url = url;
            Tint = Color.FromArgb(255, Color.FromArgb(tint));
        }

        public static readonly OttSite[] All =
        {
            new OttSite("netflix", "Netflix", "https://www.netflix.com/", 0xE50914),
            new OttSite("youtube", "YouTube", "https://www.youtube.com/", 0xFF0033),
            // Prime Video by its own address: the shop addresses differ by country.
            new OttSite("primevideo", "Prime Video", "https://www.primevideo.com/", 0x1A98FF),
            new OttSite("disneyplus", "Disney+", "https://www.disneyplus.com/", 0x0E47A1),
            new OttSite("appletv", "Apple TV", "https://tv.apple.com/", 0x8E8E93),
            new OttSite("tving", "TVING", "https://www.tving.com/", 0xFF153C),
            new OttSite("wavve", "Wavve", "https://www.wavve.com/", 0x1351F9),
            new OttSite("coupangplay", "Coupang Play", "https://www.coupangplay.com/", 0x00A5E5),
        };
    }

    /// <summary>The words on screen, in Korean on a Korean Windows and in English otherwise.</summary>
    static class Words
    {
        static readonly bool Korean =
            CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "ko";

        static string Pick(string ko, string en) { return Korean ? ko : en; }

        public static string Title { get { return Pick("Apollo OTT 등록", "Apollo OTT Add"); } }
        public static string Heading { get { return Pick("Apollo 앱 목록에 등록할 OTT를 고르세요", "Choose the streaming sites for the app list"); } }
        public static string Found { get { return Pick("{0} 설정: {1}", "{0} settings: {1}"); } }
        public static string NotFound { get { return Pick("Apollo나 Sunshine을 찾지 못했습니다. apps.json 파일을 직접 골라 주세요.", "Apollo or Sunshine was not found. Choose its apps.json yourself."); } }
        public static string Browse { get { return Pick("apps.json 고르기…", "Choose apps.json…"); } }
        public static string ColumnSite { get { return Pick("OTT", "OttSite"); } }
        public static string ColumnState { get { return Pick("상태", "State"); } }
        public static string StateNone { get { return Pick("없음", "Not added"); } }
        public static string StateAdded { get { return Pick("등록됨", "Added"); } }
        public static string StateOwn { get { return Pick("직접 만든 항목 있음 (그대로 둠)", "Has your own entry (left alone)"); } }
        public static string Note { get { return Pick(
            "고른 OTT는 Edge에서 전체 화면으로 열립니다. 이 PC의 Edge에서 한 번 로그인해 두세요.",
            "A chosen site opens in Edge in full screen. Sign in to it once in Edge on this PC."); } }
        public static string Apply { get { return Pick("적용", "Apply"); } }
        public static string Close { get { return Pick("닫기", "Close"); } }
        public static string Nothing { get { return Pick("바뀐 것이 없습니다.", "Nothing has changed."); } }
        public static string Confirm { get { return Pick(
            "{0} 서비스를 다시 시작합니다. 지금 보고 있는 화면이 있으면 끊깁니다.\n계속할까요?",
            "{0} will be restarted. A stream that is running now is cut.\nGo on?"); } }
        public static string Done { get { return Pick(
            "끝났습니다. Lumelight나 Moonlight의 앱 목록을 다시 열어 보세요.",
            "Done. Open the app list in Lumelight or Moonlight again."); } }
        public static string DoneNoRestart { get { return Pick(
            "목록은 바꿨지만 {0} 서비스를 다시 시작하지 못했습니다. 직접 다시 시작해 주세요.\n({1})",
            "The list is changed, but {0} could not be restarted. Restart it yourself.\n({1})"); } }
        public static string Failed { get { return Pick("실패했습니다: {0}", "It failed: {0}"); } }
        public static string NeedAdmin { get { return Pick(
            "Apollo의 설정 폴더를 바꾸려면 관리자 권한이 필요합니다.",
            "Changing Apollo's settings folder needs administrator rights."); } }
        public static string OwnKept { get { return Pick(
            "직접 만든 항목은 이 프로그램이 바꾸지 않습니다. Apollo의 웹 화면에서 고치세요.",
            "This program does not change an entry you made yourself. Change it in Apollo's web page."); } }
    }

    /// <summary>The Apollo or Sunshine on this PC: where its app list is and which service runs it.</summary>
    sealed class Host
    {
        public string Product, ConfigFolder, AppsFile, ServiceName;

        public static Host Find()
        {
            var roots = new List<string>();
            foreach (string name in new[] { "ProgramW6432", "ProgramFiles", "ProgramFiles(x86)" })
            {
                string root = Environment.GetEnvironmentVariable(name);
                if (!string.IsNullOrEmpty(root) && !roots.Contains(root)) roots.Add(root);
            }
            Host first = null;
            foreach (string product in new[] { "Apollo", "Sunshine" })
            {
                foreach (string root in roots)
                {
                    string folder = Path.Combine(root, product, "config");
                    if (!Directory.Exists(folder)) continue;
                    Host host = In(folder, product);
                    if (ServiceRuns(host.ServiceName)) return host;
                    if (first == null) first = host;
                }
            }
            return first;
        }

        /// <summary>The host whose apps.json the user picked, or a folder given for a trial.</summary>
        public static Host In(string folder, string product)
        {
            var host = new Host();
            host.ConfigFolder = folder;
            host.Product = product != null ? product
                : folder.IndexOf("Sunshine", StringComparison.OrdinalIgnoreCase) >= 0 ? "Sunshine" : "Apollo";
            host.ServiceName = host.Product + "Service";
            host.AppsFile = Path.Combine(folder, "apps.json");
            // sunshine.conf can move the app list elsewhere.
            string conf = Path.Combine(folder, "sunshine.conf");
            if (File.Exists(conf))
            {
                foreach (string line in File.ReadAllLines(conf))
                {
                    Match match = Regex.Match(line, @"^\s*file_apps\s*=\s*(.+?)\s*$");
                    if (!match.Success) continue;
                    string path = match.Groups[1].Value.Trim('"');
                    if (!Path.IsPathRooted(path)) path = Path.Combine(folder, path);
                    host.AppsFile = path;
                }
            }
            return host;
        }

        static bool ServiceRuns(string name)
        {
            try
            {
                using (var service = new ServiceController(name))
                    return service.Status == ServiceControllerStatus.Running;
            }
            catch (Exception) { return false; }
        }

        /// <summary>Restarts the service so that it reads the list again. Null when it worked.</summary>
        public string Restart()
        {
            try
            {
                using (var service = new ServiceController(ServiceName))
                {
                    TimeSpan wait = TimeSpan.FromSeconds(40);
                    if (service.Status != ServiceControllerStatus.Stopped)
                    {
                        service.Stop();
                        service.WaitForStatus(ServiceControllerStatus.Stopped, wait);
                    }
                    service.Start();
                    service.WaitForStatus(ServiceControllerStatus.Running, wait);
                }
                return null;
            }
            catch (Exception e)
            {
                return e.InnerException != null ? e.InnerException.Message : e.Message;
            }
        }
    }

    /// <summary>The app list file, read into plain dictionaries so that nothing in it is lost.</summary>
    sealed class AppList
    {
        public const string Script = "ott-open.ps1";

        public enum State { None, Added, Own }

        readonly Host host;
        readonly Dictionary<string, object> root;
        readonly List<object> apps = new List<object>();

        public AppList(Host host)
        {
            this.host = host;
            string text = File.ReadAllText(host.AppsFile, Encoding.UTF8);
            var json = new JavaScriptSerializer();
            root = json.DeserializeObject(text) as Dictionary<string, object>;
            if (root == null) throw new InvalidDataException("apps.json is not a JSON object");
            object list;
            if (root.TryGetValue("apps", out list) && list is IEnumerable && !(list is string))
                foreach (object app in (IEnumerable)list) apps.Add(app);
        }

        static string Text(Dictionary<string, object> app, string key)
        {
            object value;
            return app != null && app.TryGetValue(key, out value) ? value as string : null;
        }

        /// <summary>The id of the site an entry of ours opens, or null for anybody else's entry.</summary>
        static string OursFor(Dictionary<string, object> app)
        {
            object value;
            if (app == null || !app.TryGetValue("detached", out value)) return null;
            var lines = value as IEnumerable;
            if (lines == null || value is string) return null;
            foreach (object line in lines)
            {
                string command = line as string;
                if (command == null || command.IndexOf(Script, StringComparison.OrdinalIgnoreCase) < 0) continue;
                Match match = Regex.Match(command, @"-Id\s+([A-Za-z0-9_-]+)");
                if (match.Success) return match.Groups[1].Value;
            }
            return null;
        }

        int IndexOf(OttSite site, bool ours)
        {
            for (int i = 0; i < apps.Count; i++)
            {
                var app = apps[i] as Dictionary<string, object>;
                string id = OursFor(app);
                if (ours)
                {
                    if (string.Equals(id, site.Id, StringComparison.OrdinalIgnoreCase)) return i;
                }
                else if (id == null && string.Equals(Text(app, "name"), site.Name, StringComparison.OrdinalIgnoreCase))
                {
                    return i;
                }
            }
            return -1;
        }

        public State StateOf(OttSite site)
        {
            if (IndexOf(site, true) >= 0) return State.Added;
            return IndexOf(site, false) >= 0 ? State.Own : State.None;
        }

        string CoverPath(OttSite site)
        {
            return Path.Combine(host.ConfigFolder, "covers", "ott-" + site.Id + ".png");
        }

        string Command(OttSite site)
        {
            return "powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \""
                + Path.Combine(host.ConfigFolder, Script) + "\" -Url " + site.Url + " -Id " + site.Id;
        }

        /// <summary>Makes the list hold exactly the wanted sites of ours. True when it changed.</summary>
        public bool Set(ICollection<OttSite> wanted)
        {
            bool changed = false;
            foreach (OttSite site in OttSite.All)
            {
                int at = IndexOf(site, true);
                bool want = wanted.Contains(site);
                if (at >= 0 && !want)
                {
                    apps.RemoveAt(at);
                    changed = true;
                }
                else if (want && at < 0 && IndexOf(site, false) < 0)
                {
                    var app = new Dictionary<string, object>();
                    app["name"] = site.Name;
                    app["detached"] = new object[] { Command(site) };
                    app["image-path"] = CoverPath(site);
                    app["uuid"] = Guid.NewGuid().ToString().ToUpperInvariant();
                    apps.Add(app);
                    changed = true;
                }
                else if (want && at >= 0)
                {
                    // Ours already: bring the command and the picture up to date.
                    var app = (Dictionary<string, object>)apps[at];
                    string command = Command(site);
                    var lines = app["detached"] as IEnumerable;
                    string now = null;
                    foreach (object line in lines) { now = line as string; break; }
                    if (now != command || Text(app, "image-path") != CoverPath(site))
                    {
                        app["detached"] = new object[] { command };
                        app["image-path"] = CoverPath(site);
                        changed = true;
                    }
                }
            }
            return changed;
        }

        /// <summary>Writes the list, the script and the pictures. The first original is kept.</summary>
        public void Save()
        {
            string first = host.AppsFile + ".before-ott-add";
            if (!File.Exists(first)) File.Copy(host.AppsFile, first);
            File.Copy(host.AppsFile, host.AppsFile + ".bak", true);

            using (Stream script = Assembly.GetExecutingAssembly().GetManifestResourceStream(Script))
            using (Stream file = File.Create(Path.Combine(host.ConfigFolder, Script)))
                script.CopyTo(file);

            Directory.CreateDirectory(Path.Combine(host.ConfigFolder, "covers"));
            foreach (OttSite site in OttSite.All)
                if (IndexOf(site, true) >= 0) Cover.Draw(site, CoverPath(site));

            root["apps"] = apps.ToArray();
            var text = new StringBuilder();
            Json.Write(text, root, 0);
            text.Append("\n");
            File.WriteAllText(host.AppsFile, text.ToString(), new UTF8Encoding(false));
        }
    }

    /// <summary>Writes JSON that a person can read, leaving every value as it was.</summary>
    static class Json
    {
        public static void Write(StringBuilder to, object value, int depth)
        {
            if (value == null) { to.Append("null"); return; }
            var text = value as string;
            if (text != null) { Quote(to, text); return; }
            if (value is bool) { to.Append((bool)value ? "true" : "false"); return; }
            var map = value as IDictionary<string, object>;
            if (map != null)
            {
                if (map.Count == 0) { to.Append("{}"); return; }
                to.Append("{\n");
                int n = 0;
                foreach (KeyValuePair<string, object> pair in map)
                {
                    Indent(to, depth + 1);
                    Quote(to, pair.Key);
                    to.Append(": ");
                    Write(to, pair.Value, depth + 1);
                    to.Append(++n < map.Count ? ",\n" : "\n");
                }
                Indent(to, depth);
                to.Append("}");
                return;
            }
            var list = value as IEnumerable;
            if (list != null)
            {
                var items = new List<object>();
                foreach (object item in list) items.Add(item);
                if (items.Count == 0) { to.Append("[]"); return; }
                to.Append("[\n");
                for (int i = 0; i < items.Count; i++)
                {
                    Indent(to, depth + 1);
                    Write(to, items[i], depth + 1);
                    to.Append(i + 1 < items.Count ? ",\n" : "\n");
                }
                Indent(to, depth);
                to.Append("]");
                return;
            }
            var number = value as IFormattable;
            to.Append(number != null ? number.ToString(null, CultureInfo.InvariantCulture) : value.ToString());
        }

        static void Indent(StringBuilder to, int depth) { to.Append(' ', depth * 2); }

        static void Quote(StringBuilder to, string text)
        {
            to.Append('"');
            foreach (char c in text)
            {
                switch (c)
                {
                    case '"': to.Append("\\\""); break;
                    case '\\': to.Append("\\\\"); break;
                    case '\n': to.Append("\\n"); break;
                    case '\r': to.Append("\\r"); break;
                    case '\t': to.Append("\\t"); break;
                    default:
                        if (c < ' ') to.Append("\\u").Append(((int)c).ToString("x4"));
                        else to.Append(c);
                        break;
                }
            }
            to.Append('"');
        }
    }

    /// <summary>A plain picture for the app list: the site's name on its colour. No logos.</summary>
    static class Cover
    {
        public static void Draw(OttSite site, string path)
        {
            const int Width = 600, Height = 800;
            using (var picture = new Bitmap(Width, Height, PixelFormat.Format32bppArgb))
            {
                using (Graphics g = Graphics.FromImage(picture))
                {
                    g.SmoothingMode = SmoothingMode.AntiAlias;
                    g.TextRenderingHint = TextRenderingHint.AntiAlias;
                    Color dark = Color.FromArgb(18, 18, 20);
                    Color deep = Color.FromArgb(site.Tint.R / 3, site.Tint.G / 3, site.Tint.B / 3);
                    using (var back = new LinearGradientBrush(new Rectangle(0, 0, Width, Height), deep, dark, 90f))
                        g.FillRectangle(back, 0, 0, Width, Height);
                    using (var band = new SolidBrush(site.Tint))
                        g.FillRectangle(band, 0, Height - 14, Width, 14);

                    float size = 96f;
                    Font font = new Font("Segoe UI", size, FontStyle.Bold, GraphicsUnit.Pixel);
                    while (size > 30f && g.MeasureString(site.Name, font).Width > Width - 70)
                    {
                        font.Dispose();
                        size -= 4f;
                        font = new Font("Segoe UI", size, FontStyle.Bold, GraphicsUnit.Pixel);
                    }
                    using (font)
                    using (var format = new StringFormat())
                    {
                        format.Alignment = StringAlignment.Center;
                        format.LineAlignment = StringAlignment.Center;
                        g.DrawString(site.Name, font, Brushes.White, new RectangleF(0, 0, Width, Height), format);
                    }
                }
                string temp = path + ".tmp";
                picture.Save(temp, ImageFormat.Png);
                if (File.Exists(path)) File.Delete(path);
                File.Move(temp, path);
            }
        }
    }

    sealed class Window : Form
    {
        Host host;
        AppList list;
        readonly Label where = new Label();
        readonly ListView sites = new ListView();
        readonly Button browse = new Button();
        readonly Button apply = new Button();
        readonly Label status = new Label();
        bool ready;
        float scale = 1f;

        /// <summary>A length drawn for a 100% screen, at this screen's scale.</summary>
        int S(int length) { return (int)Math.Round(length * scale); }

        public Window()
        {
            Text = Words.Title;
            Font = new Font("Segoe UI", 10f);
            // Sizes are scaled here by hand: a window built in code is not scaled reliably.
            AutoScaleMode = AutoScaleMode.None;
            using (Graphics g = CreateGraphics()) scale = g.DpiX / 96f;
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            StartPosition = FormStartPosition.CenterScreen;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            ClientSize = new Size(S(580), S(540));
            Padding = new Padding(S(18));

            var page = new TableLayoutPanel();
            page.Dock = DockStyle.Fill;
            page.ColumnCount = 1;
            page.RowCount = 6;
            page.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            page.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            page.RowStyles.Add(new RowStyle(SizeType.Percent, 100f));
            page.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            page.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            page.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            Controls.Add(page);

            var heading = new Label();
            heading.Text = Words.Heading;
            heading.Font = new Font(Font.FontFamily, 13f, FontStyle.Bold);
            heading.AutoSize = true;
            heading.MaximumSize = new Size(S(540), 0);
            heading.Margin = new Padding(0, 0, 0, S(6));
            page.Controls.Add(heading, 0, 0);

            where.AutoSize = true;
            where.MaximumSize = new Size(S(540), 0);
            where.ForeColor = SystemColors.GrayText;
            where.Margin = new Padding(0, 0, 0, S(10));
            page.Controls.Add(where, 0, 1);

            sites.View = View.Details;
            sites.CheckBoxes = true;
            sites.FullRowSelect = true;
            sites.HeaderStyle = ColumnHeaderStyle.Nonclickable;
            sites.Dock = DockStyle.Fill;
            sites.Columns.Add(Words.ColumnSite, S(190));
            sites.Columns.Add(Words.ColumnState, S(330));
            sites.ItemCheck += OnCheck;
            page.Controls.Add(sites, 0, 2);

            var note = new Label();
            note.Text = Words.Note;
            note.AutoSize = true;
            note.MaximumSize = new Size(S(540), 0);
            note.Margin = new Padding(0, S(10), 0, S(6));
            page.Controls.Add(note, 0, 3);

            status.AutoSize = true;
            status.MaximumSize = new Size(S(540), 0);
            status.MinimumSize = new Size(0, S(44));
            status.Margin = new Padding(0, 0, 0, S(10));
            page.Controls.Add(status, 0, 4);

            var buttons = new FlowLayoutPanel();
            buttons.FlowDirection = FlowDirection.RightToLeft;
            buttons.AutoSize = true;
            buttons.Dock = DockStyle.Fill;
            buttons.Margin = new Padding(0);
            var close = new Button();
            close.Text = Words.Close;
            close.AutoSize = true;
            close.MinimumSize = new Size(S(96), S(34));
            close.Click += delegate { Close(); };
            apply.Text = Words.Apply;
            apply.AutoSize = true;
            apply.MinimumSize = new Size(S(96), S(34));
            apply.Click += delegate { ApplyNow(); };
            browse.Text = Words.Browse;
            browse.AutoSize = true;
            browse.MinimumSize = new Size(S(96), S(34));
            browse.Click += delegate { Choose(); };
            buttons.Controls.Add(close);
            buttons.Controls.Add(apply);
            buttons.Controls.Add(browse);
            page.Controls.Add(buttons, 0, 5);
            AcceptButton = apply;
            CancelButton = close;

            Use(Host.Find());
        }

        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e);
            ready = true;    // the list reports every box once while it is being made
        }

        void Use(Host found)
        {
            host = found;
            list = null;
            status.Text = "";
            if (host != null && File.Exists(host.AppsFile))
            {
                try { list = new AppList(host); }
                catch (Exception e) { status.Text = string.Format(Words.Failed, e.Message); }
            }
            where.Text = list != null
                ? string.Format(Words.Found, host.Product, host.AppsFile)
                : Words.NotFound;
            browse.Visible = list == null;
            apply.Enabled = list != null;
            Fill();
        }

        void Fill()
        {
            bool was = ready;
            ready = false;
            sites.Items.Clear();
            foreach (OttSite site in OttSite.All)
            {
                AppList.State state = list != null ? list.StateOf(site) : AppList.State.None;
                var row = new ListViewItem(site.Name);
                row.Tag = site;
                row.Checked = state != AppList.State.None;
                row.SubItems.Add(state == AppList.State.Added ? Words.StateAdded
                    : state == AppList.State.Own ? Words.StateOwn : Words.StateNone);
                if (state == AppList.State.Own) row.ForeColor = SystemColors.GrayText;
                sites.Items.Add(row);
            }
            ready = was;
        }

        // An entry the user made stays as it is: its box cannot be changed here.
        void OnCheck(object sender, ItemCheckEventArgs e)
        {
            if (list == null) return;
            var site = (OttSite)sites.Items[e.Index].Tag;
            if (list.StateOf(site) == AppList.State.Own)
            {
                e.NewValue = CheckState.Checked;
                if (ready) status.Text = Words.OwnKept;
            }
        }

        void Choose()
        {
            using (var dialog = new OpenFileDialog())
            {
                dialog.Filter = "apps.json|apps.json|JSON|*.json";
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                Host chosen = Host.In(Path.GetDirectoryName(dialog.FileName), null);
                chosen.AppsFile = dialog.FileName;
                Use(chosen);
            }
        }

        void ApplyNow()
        {
            if (list == null) return;
            var wanted = new List<OttSite>();
            foreach (ListViewItem row in sites.Items)
                if (row.Checked) wanted.Add((OttSite)row.Tag);
            try
            {
                list = new AppList(host);    // read again: the list may have changed meanwhile
                if (!list.Set(wanted))
                {
                    status.Text = Words.Nothing;
                    return;
                }
                if (MessageBox.Show(this, string.Format(Words.Confirm, host.Product), Words.Title,
                        MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK)
                {
                    Use(host);
                    return;
                }
                Cursor = Cursors.WaitCursor;
                list.Save();
                string problem = host.Restart();
                Use(host);
                status.Text = problem == null ? Words.Done
                    : string.Format(Words.DoneNoRestart, host.Product, problem);
            }
            catch (Exception e)
            {
                status.Text = string.Format(Words.Failed, e.Message);
            }
            finally
            {
                Cursor = Cursors.Default;
            }
        }
    }

    static class Program
    {
        [STAThread]
        static int Main(string[] args)
        {
            // --trial <folder> <ids>: changes the apps.json in that folder and restarts nothing.
            // For checking the program against a copy of a real settings folder.
            if (args.Length >= 2 && args[0] == "--trial")
                return Trial(args[1], args.Length > 2 ? args[2] : "");

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            if (!IsAdmin())
            {
                try
                {
                    var again = new ProcessStartInfo(Application.ExecutablePath);
                    again.UseShellExecute = true;
                    again.Verb = "runas";
                    Process.Start(again);
                }
                catch (Win32Exception)
                {
                    MessageBox.Show(Words.NeedAdmin, Words.Title, MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    return 1;
                }
                return 0;
            }
            Application.Run(new Window());
            return 0;
        }

        static bool IsAdmin()
        {
            using (WindowsIdentity me = WindowsIdentity.GetCurrent())
                return new WindowsPrincipal(me).IsInRole(WindowsBuiltInRole.Administrator);
        }

        static int Trial(string folder, string ids)
        {
            string log = Path.Combine(folder, "ott-add-trial.log");
            try
            {
                Host host = Host.In(folder, null);
                var list = new AppList(host);
                var wanted = new List<OttSite>();
                foreach (string id in ids.Split(new[] { ',' }, StringSplitOptions.RemoveEmptyEntries))
                    foreach (OttSite site in OttSite.All)
                        if (site.Id == id.Trim()) wanted.Add(site);
                bool changed = list.Set(wanted);
                if (changed) list.Save();
                var report = new StringBuilder();
                report.AppendLine(changed ? "changed" : "nothing to change");
                var after = new AppList(host);
                foreach (OttSite site in OttSite.All)
                    report.AppendLine(site.Id + ": " + after.StateOf(site));
                File.WriteAllText(log, report.ToString());
                return 0;
            }
            catch (Exception e)
            {
                File.WriteAllText(log, "failed: " + e);
                return 2;
            }
        }
    }
}
