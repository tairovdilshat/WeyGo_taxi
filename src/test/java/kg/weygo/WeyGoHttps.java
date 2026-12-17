package kg.weygo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Local-only launcher for IntelliJ. The production JAR does not include test sources. */
public final class WeyGoHttps {
    private static final String PORT = "18080";

    private static String executable() {
        var programFiles = System.getenv("ProgramFiles");
        if (programFiles != null) {
            Path exe = Path.of(programFiles, "Tailscale", "tailscale.exe");
            if (Files.isRegularFile(exe)) return exe.toString();
        }
        return "tailscale";
    }

    private static void checkServe(String exe) throws IOException, InterruptedException {
        Process status;
        try {
            status = new ProcessBuilder(exe, "serve", "status", "--json")
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        } catch (IOException missing) {
            throw new IOException("Установите Tailscale и войдите в свою учётную запись.", missing);
        }
        try {
            if (!status.waitFor(10, TimeUnit.SECONDS) || status.exitValue()!=0)
                throw new IOException("Проверьте, что Tailscale запущен и подключён.");
            String config = new String(status.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("\\s+", "");
            if (!config.equals("{}") && !config.equals("null"))
                throw new IOException("Уже настроен Tailscale Serve или Funnel. Проверьте tailscale serve status. Существующие настройки сохранены.");
        } finally {
            if (status.isAlive()) status.destroyForcibly();
        }
    }

    public static void main(String[] args) throws Exception {
        String exe = executable();
        checkServe(exe);
        WeyGoApplication.main(new String[]{
                "--server.address=127.0.0.1", "--server.port=" + PORT,
                "--server.ssl.enabled=false", "--server.forward-headers-strategy=framework",
                "--server.servlet.session.cookie.secure=true"
        });
        // Keep Serve in the foreground and never publish via Funnel.
        System.out.println("Откройте на телефоне ссылку https://…ts.net из вывода Tailscale.");
        Process serve = null;
        int result = 1;
        try {
            serve = new ProcessBuilder(exe, "serve", "--https=443", PORT)
                    .redirectErrorStream(true).start();
            Process active = serve;
            Runtime.getRuntime().addShutdownHook(new Thread(active::destroy, "stop-weygo-serve"));
            try (var lines = serve.inputReader(StandardCharsets.UTF_8)) {
                String line;
                while ((line = lines.readLine()) != null) System.out.println(line);
            }
            result = serve.waitFor();
        } catch (IOException e) {
            System.err.println("Не удалось открыть HTTPS. " + e.getMessage());
        } finally {
            if (serve != null && serve.isAlive()) serve.destroy();
            System.exit(result);
        }
    }
}
