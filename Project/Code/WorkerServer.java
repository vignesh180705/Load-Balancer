import java.io.*;
import java.net.*;
import java.util.*;
import java.lang.management.*;
import javax.swing.*;

class WorkerServer {
    private ServerSocket server;
    private FileServer fileServer;
    private JTextArea text;
    private DataInputStream in;
    private DataOutputStream out;
    private int port;

    public WorkerServer(int port, JTextArea text, FileServer fileServer) {
        this.text = text;
        this.fileServer = fileServer;
        this.port = port;
        new Thread(() -> startServer(port)).start();
    }

    private void startServer(int port) {
        try {
            server = new ServerSocket(port);
            text.append("Worker Server started on port " + port + "\n");

            while (true) {
                Socket clientSocket = server.accept();
                in = new DataInputStream(clientSocket.getInputStream());
                out = new DataOutputStream(clientSocket.getOutputStream());

                String request = in.readUTF();
                if ("PING".equals(request)) {
                    out.writeUTF("PONG");
                    clientSocket.close();
                    continue;
                }
                if ("exit".equals(request)) {
                    server.close();
                    break;
                }
                text.append("Received request: " + request + " on port " + port + "\n");
                Thread.sleep(5000);
                
                String[] arr = request.split(":", 2);
                if (arr.length < 2) {
                    out.writeUTF("Invalid request format. \nGiven Request: " + request);
                    clientSocket.close();
                    continue;
                }

                String task = arr[0].trim();
                String req = arr[1].trim();

                String result = processTask(task, req);
                out.writeUTF(result);

                text.append("Processed: " + result + "\n");
                clientSocket.close();
            }
        } catch (Exception e) {
            text.append("Server error: " + e.getMessage() + "\n");
        }
    }

    private double getCpuLoad() {
        OperatingSystemMXBean osBean = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        return ((osBean.getSystemLoadAverage()==-1)?Math.random():osBean.getSystemLoadAverage());
    }

    private double getMemoryUsage() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (double) runtime.maxMemory();
    }

    private String processTask(String task, String req) {
        long startTime = System.nanoTime();
        double cpuLoad = getCpuLoad();
        double memUsage = getMemoryUsage();
        
        String result = "";
        try {
            switch (task.toUpperCase()) {
                case "FACTORIAL": result = factorial(Integer.parseInt(req)); break;
                case "SORT": result = sortNumbers(req); break;
                case "FIBONACCI": result = fibonacci(Integer.parseInt(req)); break;
                case "SUBSTRING": result = substringFinder(req); break;
                case "WORDCOUNT": {
                    String fileContent = fileServer.getFileContent(req);
                    if (fileContent == null){
                        result = "File not found";
                    }
                    int count = fileContent.trim().isEmpty() ? 0 : fileContent.trim().split("\\s+").length;
                    result = "Word Count: " + count;
                    break;
                }
                default: result = "Unknown task";
            }
        } finally {
            long duration = System.nanoTime() - startTime;
            text.append(String.format("Task completed in %.2fms | CPU: %.2f | Memory: %.2f%%\n",duration/1e6, cpuLoad, memUsage*100));
            
            if (duration > 500_000_000L) {
                try (Socket lbSocket = new Socket("localhost", 8080);
                     DataOutputStream out = new DataOutputStream(lbSocket.getOutputStream())) {
                    out.writeUTF("METRICS:" + port + ":" + cpuLoad + ":" + memUsage);
                } catch (IOException e) {
                    text.append("Failed to send metrics: " + e.getMessage() + "\n");
                }
            }
        }
        return result;
    }
    private String factorial(int n) {
            if (n < 0){
                return "Invalid input";
            }
            if (n == 0){
                return "Factorial of 0 is 1";
            }
            long f = 1;
            for (int i = 1; i <= n; i++){
                f*=i;
            }
            return "Factorial of " + n + " is " + f;
        }

    private String sortNumbers(String numbers) {
        String[] arr = numbers.split(",");
        int[] numArr = Arrays.stream(arr).mapToInt(Integer::parseInt).toArray();
        Arrays.sort(numArr);
        return "Sorted Numbers: " + Arrays.toString(numArr);
    }

    private String fibonacci(int n) {
        if (n <= 0) {
			return "Invalid input";
		}
        int a = 0, b = 1;
        for (int i = 2; i <= n; i++) {
            int temp = b;
            b = a + b;
            a = temp;
        }
        return "Fibonacci(" + n + ") = " + b;
    }

    private String substringFinder(String input) {
        String[] arr = input.split(",");
        if (arr.length < 2){
			return "Invalid input";
		}
        return arr[0].contains(arr[1]) ? "Substring found" : "Substring not found";
    }

    private String wordCount(String filename) {
        try {
            BufferedReader reader = new BufferedReader(new FileReader(filename));
            int count = 0;
			String line;
            while ((line=reader.readLine()) != null){
				count += line.split("\\s+").length;
			}
            reader.close();
            return "Word count: " + count;
        } 
		catch (IOException e) {
            return "File not found";
        }
    }
}
