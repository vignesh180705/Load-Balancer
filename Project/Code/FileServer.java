import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import javax.swing.*;

public class FileServer {
    private ServerSocket fileServer;
    private JTextArea text;
    private String lastFileName;
    private String lastFileContent;
    private Map<String, Long> fileAccessMetrics = new HashMap<>();
    private Map<String, Integer> fileAccessCounts = new HashMap<>();

    public FileServer(int filePort, JTextArea text) {
        this.text = text;
        new Thread(() -> startFileServer(filePort)).start();
    }

    private void startFileServer(int filePort) {
        try {
            fileServer = new ServerSocket(filePort);
            text.append("File Server started on port " + filePort + "\n");

            while (true) {
                try{
                    Socket fileSocket = fileServer.accept();
                    receiveFile(fileSocket);
                }
                catch(SocketException se){
                    break;
                }
            }
        } catch (IOException e) {
            text.append("File Server error: " + e.getMessage() + "\n");
        }
    }

    private void receiveFile(Socket fileSocket) {
        try {
            DataInputStream fin = new DataInputStream(fileSocket.getInputStream());
            String filename = fin.readUTF();
            long fileSize = fin.readLong();

            if (fileSize <= 0) {
                text.append("Invalid file size\n");
                fileSocket.close();
                return;
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int bytesRead;
            while ((bytesRead = fin.read(buffer)) != -1) {
                bos.write(buffer, 0, bytesRead);
            }

            lastFileName = filename;
            lastFileContent = bos.toString(StandardCharsets.UTF_8.name());
            logFileAccess(filename);
            
            text.append("File received: " + filename + " (Access count: " + fileAccessCounts.getOrDefault(filename, 0) + ")\n");
            
            bos.close();
            fin.close();
            fileSocket.close();
        } catch (IOException e) {
            text.append("File upload failed: " + e.getMessage() + "\n");
        }
    }

    public void logFileAccess(String filename) {
        fileAccessMetrics.put(filename, System.currentTimeMillis());
        fileAccessCounts.put(filename, fileAccessCounts.getOrDefault(filename, 0) + 1);
    }

    public Map<String, Long> getHotFiles() {
        long threshold = System.currentTimeMillis() - 300000;
        return fileAccessMetrics.entrySet().stream().filter(e -> e.getValue() > threshold).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void stopServer() {
        try {
            if (fileServer != null && !fileServer.isClosed()) {
                fileServer.close();
                text.append("File Server stopped\n");
            }
        } catch (IOException e) {
            text.append("Error stopping File Server: " + e.getMessage() + "\n");
        }
    }

    public String getFileContent(String filename) {
        if (filename.equals(lastFileName)) {
            return lastFileContent;
        }
        return null;
    }
}

