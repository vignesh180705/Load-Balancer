import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;
import java.awt.*;
import java.time.*;

class LoadBalancer {
    private ServerSocket loadBalancerSocket;
    private java.util.List<ServerInfo> servers = new ArrayList<>();
    private int maxServers;
    private JFrame frame, healthFrame;
    private JTextArea text, healthText;
    private JButton start, stop;
    private boolean running = false;
    private FileServer fileServer;
    Map<Integer, Double> serverWeights = new ConcurrentHashMap<>();
    private Map<Integer, Double> cpuMetrics = new ConcurrentHashMap<>();
    private Map<Integer, Double> memoryMetrics = new ConcurrentHashMap<>();
    Deque<String> requestQueue = new ArrayDeque<>();
    protected boolean isNightMode = false;
    private ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);

    public LoadBalancer() {
        frame = new JFrame("Load Balancer");
        frame.setSize(600, 500);
        text = new JTextArea();
        JScrollPane scroll = new JScrollPane(text);
        start = new JButton("Start");

        JPanel inputPanel = new JPanel();
        inputPanel.add(new JLabel("Max Servers:"));
        JTextField maxServerInput = new JTextField(5);
        inputPanel.add(maxServerInput);

        start.addActionListener(e -> {
            try {
                maxServers = Integer.parseInt(maxServerInput.getText());
                startLoadBalancer(8080);
                initHealthFrame();
                System.out.println("Maximum no of servers: " + maxServers);
            } catch (NumberFormatException ex) {
                text.append("Please enter a valid number.\n");
            }
        });

        stop = new JButton("Stop");
        stop.addActionListener(e -> stopLoadBalancer());
        stop.setEnabled(false);
        JButton exit = new JButton("Exit");
        exit.addActionListener(e -> {
            stopLoadBalancer();
            if (healthFrame != null){
                healthFrame.dispose();
            }
            frame.dispose();
            System.exit(0);
        });
        JPanel buttonPanel = new JPanel();
        buttonPanel.add(start);
        buttonPanel.add(stop);
        buttonPanel.add(exit);
        frame.setLayout(new BorderLayout());
        frame.add(scroll, BorderLayout.CENTER);
        frame.add(inputPanel, BorderLayout.NORTH);
        frame.add(buttonPanel, BorderLayout.SOUTH);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
        
        scheduler.scheduleAtFixedRate(this::checkTimeMode, 0, 5, TimeUnit.MINUTES);
        scheduler.scheduleAtFixedRate(this::updateServerWeights, 1, 1, TimeUnit.MINUTES);
        JButton breakServerBtn = new JButton("Break Random Server");
        breakServerBtn.addActionListener(e -> {
            if (!servers.isEmpty()) {
                int randomIndex = new Random().nextInt(servers.size());
                servers.get(randomIndex).setManuallyUnhealthy(true);
                text.append("Manually marked server " +  servers.get(randomIndex).port + " as unhealthy\n");
                checkServerHealth(); 
            }
        });
        buttonPanel.add(breakServerBtn);
    }

     void updateServerWeights() {
        servers.forEach(server -> {
            double cpu = cpuMetrics.getOrDefault(server.port, 0.1);
            double memory = memoryMetrics.getOrDefault(server.port, 0.1);
            double connections = server.getActiveConnections();
            double weight = 1.0 / (0.6*cpu + 0.3*memory + 0.1*(connections/10.0));
            serverWeights.put(server.port, weight);
        });
    }

    private void checkTimeMode() {
        int hour = LocalTime.now().getHour();
        isNightMode = hour > 20 || hour < 6;
        if (isNightMode && servers.size() > 1) {
            scaleDown();
            text.append("Night mode activated - reduced server count\n");
        }
    }

    public synchronized void tryScaleDown() {
        if (servers.size() <= 1){
            return;
        }
        boolean hasIdleServer = servers.stream().anyMatch(s -> s.getActiveConnections() == 0);
        if (hasIdleServer){
            scaleDown();
        }
    }

    public synchronized boolean shouldScaleUp() {
        if (servers.size() >= maxServers) return false;
        for (ServerInfo server : servers) {
            if (server.getActiveConnections() == 0) return false;
        }
        return true;
    }

    public static String getLocalIP() {
        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            return "Unable to get IP Address";
        }
    }

    public void initHealthFrame() {
        healthFrame = new JFrame("Server Health");
        healthFrame.setSize(400, 300);
        healthText = new JTextArea();
        healthText.setEditable(false);
        JScrollPane scroll = new JScrollPane(healthText);
        healthFrame.add(scroll);
        healthFrame.setVisible(true);
        try{
            new javax.swing.Timer(1000, e -> checkServerHealth()).start();
        }
        catch(Exception e){

        }
    }
public void checkServerHealth() {
    SwingUtilities.invokeLater(() -> {
        healthText.setText(""); 
        for (ServerInfo server : servers) {
            boolean healthy = server.isHealthy();
            healthText.append(String.format(
                "Server %d - Connections: %d - Weight: %.2f - Status: %s%n",
                server.port,
                server.getActiveConnections(),
                serverWeights.getOrDefault(server.port, 1.0),
                healthy ? "HEALTHY" : "UNHEALTHY"
            ));
        }
    });
}
    public void startLoadBalancer(int port) {
        fileServer = new FileServer(9090, text);
        new Thread(() -> {
            try {
                loadBalancerSocket = new ServerSocket(port);
                text.append("Load Balancer started on port " + port + "\n");
                text.append("IP Address: "+getLocalIP()+"\n");
                running = true;
                start.setEnabled(false);
                stop.setEnabled(true);
                startWorkerServers(Math.min(1, maxServers));
                while (running) {
                    if (!loadBalancerSocket.isClosed()){
                        try{
                            Socket clientSocket = loadBalancerSocket.accept();
                            new ClientHandler(clientSocket, servers, text, this).start();
                        }
                        catch(SocketException se){
                            break;
                        }
                    }
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();
    }

    public void stopLoadBalancer() {
        running = false;
        text.append("Stopping Load Balancer...\n");
        for (ServerInfo server : servers) {
            try {
                Socket socket = new Socket(server.hostname, server.port);
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                out.writeUTF("exit");
                socket.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        servers.clear();
        fileServer.stopServer();
        try{
            if (!loadBalancerSocket.isClosed()){
                loadBalancerSocket.close();
            } 
        } catch(IOException e){ 
            System.out.println(e); 
        }
        stop.setEnabled(false);
        start.setEnabled(true);
        text.append("All servers stopped.\n");
        scheduler.shutdown();
    }

    public void startWorkerServers(int count) {
        int serversToStart = Math.min(count, maxServers);
        for (int i = 0; i < serversToStart; i++) {
            int port = 5000 + servers.size();
            new Thread(() -> new WorkerServer(port, text, fileServer)).start();
            servers.add(new ServerInfo("localhost", port));
        }
    }

    private int nextAvailablePort = 5000;

    public synchronized void scaleUp() {
        if (servers.size() < maxServers) {
            while (isPortInUse(nextAvailablePort)){
                nextAvailablePort++;
            }
            int port = nextAvailablePort;
            new Thread(() -> new WorkerServer(port, text, fileServer)).start();
            servers.add(new ServerInfo("localhost", port));
            text.append("Scaling up: Added server on port " + port + "\n");
        } else {
            text.append("Cannot scale up: Maximum server limit reached.\n");
        }
    }

    private boolean isPortInUse(int port) {
        return servers.stream().anyMatch(s -> s.port == port);
    }

    public synchronized void scaleDown() {
        if (servers.size() <= 1) {
            text.append("Cannot scale down: At least one server must remain.\n");
            return;
        }
        long currentTime = System.currentTimeMillis();
        ServerInfo idleServer = null;
        for (ServerInfo server : servers) {
            if (server.getActiveConnections() == 0 && (currentTime - server.lastUsedTime) > 5000) {
                idleServer = server;
                break;
            }
        }
        if (idleServer != null) {
            servers.remove(idleServer);
            text.append("Scaling down: Removed idle server on port " + idleServer.port + "\n");
        } else {
            text.append("No idle servers available for scaling down.\n");
        }
    }

    public static void main(String[] args) {
        new LoadBalancer();
    }
}

class ClientHandler extends Thread {
    private Socket clientSocket;
    private java.util.List<ServerInfo> servers;
    private JTextArea text;
    private LoadBalancer balancer;

    public ClientHandler(Socket clientSocket, java.util.List<ServerInfo> servers, JTextArea text, LoadBalancer balancer) {
        this.clientSocket = clientSocket;
        this.servers = servers;
        this.text = text;
        this.balancer = balancer;
    }

    public void run() {
        try {
            synchronized (balancer) {
                if (balancer.shouldScaleUp()) balancer.scaleUp();
            }
            ServerInfo selectedServer = getOptimalServer();
            if (selectedServer == null) {
                text.append("No available servers. Request queued.\n");
                clientSocket.close();
                return;
            }
            selectedServer.incrementConnections();
            balancer.checkServerHealth();
            try{
                Socket serverSocket = new Socket(selectedServer.hostname, selectedServer.port);
                DataInputStream serverIn = new DataInputStream(serverSocket.getInputStream());
                DataOutputStream serverOut = new DataOutputStream(serverSocket.getOutputStream());
                DataInputStream clientIn = new DataInputStream(clientSocket.getInputStream());
                DataOutputStream clientOut = new DataOutputStream(clientSocket.getOutputStream());
                String request=clientIn.readUTF();
                serverOut.writeUTF(request);
                serverOut.flush();
                String response = serverIn.readUTF();
                clientOut.writeUTF(response);
                clientOut.flush();
                serverSocket.close();
                clientSocket.close();
                selectedServer.decrementConnections();
                balancer.checkServerHealth();
                balancer.tryScaleDown();
                if (balancer.isNightMode && !request.contains("URGENT")) {
                    balancer.requestQueue.add(request);
                    text.append("Night mode active - delaying non-urgent request\n");
                    return;
                }
            }
            catch(Exception e){
                
            }
            
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private ServerInfo getOptimalServer() {
        return servers.stream()
            .filter(s -> s.getActiveConnections() < 3)
            .max(Comparator.comparingDouble(s -> 
                balancer.serverWeights.getOrDefault(s.port, 1.0) / 
                (s.getActiveConnections() + 0.1)))
            .orElse(null);
    }
}

class ServerInfo {
    String hostname;
    int port;
    private int activeConnections = 0;
    public long lastUsedTime;
    private boolean manuallyUnhealthy = false;
    

public void setManuallyUnhealthy(boolean status) {
    this.manuallyUnhealthy = status;
}
	public boolean isHealthy() {
	if (manuallyUnhealthy) {
            return false; 
        }
        try (Socket socket = new Socket(hostname, port)) {
            socket.setSoTimeout(2000);
            
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());
            
            out.writeUTF("PING");
            out.flush();
           
            String response = in.readUTF();
            return "PONG".equals(response);
            
        } catch (IOException e) {
           
            return false;
        }
    }

    public ServerInfo(String hostname, int port) {
        this.hostname = hostname;
        this.port = port;
        this.lastUsedTime = System.currentTimeMillis();
    }
    public synchronized void incrementConnections() {
        activeConnections++;
    }
    public synchronized void decrementConnections() {
        if (activeConnections > 0) {
            activeConnections--;
            lastUsedTime = System.currentTimeMillis();
        }
    }
    public synchronized int getActiveConnections() {
        return activeConnections;
    }
}
