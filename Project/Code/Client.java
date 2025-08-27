import java.io.*;
import java.net.*;
import javax.swing.*;
import java.awt.*;

class Client {
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;

    private JFrame frame;
    private JTextArea textArea;
    private JTextField inputField1, inputField2;
    private JButton sendButton, exitButton, fileButton;
    private JComboBox<String> taskSelector;
    private JPanel inputPanel;
    private File selectedFile;
    private String ip;
    public Client() {
        try {
            frame = new JFrame("Client");
            frame.setSize(1000, 600);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setLayout(new BorderLayout());
            textArea = new JTextArea();
            textArea.setEditable(false);
            JScrollPane scrollPane = new JScrollPane(textArea);
            JPanel IPPanel = new JPanel();
            IPPanel.add(new JLabel("IP Address:"));
            JTextField ipaddr = new JTextField(10);
            JButton IPButton = new JButton("Connect");
            IPButton.addActionListener(e -> {
                ip = ipaddr.getText();
                
                try {
                    socket = new Socket(ip, 8080);
                    textArea.append("Connecting to Load Balancer with IP Address: " + ip + "\n");
                    IPPanel.setVisible(false);
                    inputPanel.setVisible(true);
                    in = new DataInputStream(socket.getInputStream());
                    out = new DataOutputStream(socket.getOutputStream());
                } catch (IOException ex) {
                    textArea.append("Could not connect with LoadBalancer at IP Address"+ ip + "\n");
                }
            });
            IPPanel.add(ipaddr);
            IPPanel.add(IPButton);
            frame.add(IPPanel, BorderLayout.NORTH);
            inputField1 = new JTextField(10);
            inputField2 = new JTextField(10);
            sendButton = new JButton("Send");
            exitButton = new JButton("Exit");
            fileButton = new JButton("Upload File");
            fileButton.setVisible(false); 
            sendButton.setEnabled(false);
            String[] tasks = {"SELECT A TASK","FACTORIAL", "SORT", "FIBONACCI", "SUBSTRING", "WORDCOUNT"};
            taskSelector = new JComboBox<>(tasks);
            inputPanel = new JPanel();
            inputPanel.add(new JLabel("Task: "));
            inputPanel.add(taskSelector);
            inputPanel.add(sendButton);
            inputPanel.add(exitButton);
            inputPanel.setVisible(false);
            frame.add(scrollPane, BorderLayout.CENTER);
            frame.add(inputPanel, BorderLayout.SOUTH);
            frame.setVisible(true);
            taskSelector.addActionListener(e -> updateInputFields());

            fileButton.addActionListener(e -> selectFile());

            sendButton.addActionListener(e -> sendRequest());

            exitButton.addActionListener(e -> {
                textArea.append("Exiting...\n");
                try {
                    if (socket != null && !socket.isClosed()) {
                        socket.close();
                    }
                    frame.dispose();
                } catch (IOException ex) {
                    ex.printStackTrace();
                }
            });

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateInputFields() {
        String selectedTask = (String) taskSelector.getSelectedItem();

        inputPanel.removeAll();
        inputPanel.add(new JLabel("Task: "));
        inputPanel.add(taskSelector);
        
		String input="";
        if ("SELECT A TASK".equals(selectedTask)) {
            sendButton.setEnabled(false);
        }
        else if ("SUBSTRING".equals(selectedTask)) {
            inputPanel.add(new JLabel("Substring: "));
            inputPanel.add(inputField2);
			input="String";
        } 
		else if ("WORDCOUNT".equals(selectedTask)) {
			JButton fileButton = new JButton("Upload File");
			inputPanel.add(fileButton);
			fileButton.addActionListener(e -> selectFile());
			fileButton.setVisible(true);			
        }
		else if ("FACTORIAL".equals(selectedTask) || "FIBONACCI".equals(selectedTask)) {
			input="Number";
			inputPanel.add(inputField1);
		}
		else if ("SORT".equals(selectedTask)) {
			input="Numbers separarted by comma";
		}
		if (!"WORDCOUNT".equals(selectedTask) && !"SELECT A TASK".equals(selectedTask)) {
			inputPanel.add(new JLabel(input+": "));
			inputPanel.add(inputField1);
			inputPanel.add(sendButton);
            sendButton.setEnabled(true);
		}        
        inputPanel.add(exitButton);
        frame.revalidate();
        frame.repaint();
    }
	
	private void selectFile() {
		JFileChooser fileChooser = new JFileChooser();
		fileButton.setEnabled(false);
		if (fileChooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
			
			selectedFile = fileChooser.getSelectedFile();
			textArea.append("Selected File: " + selectedFile.getName() + "\n");	
			new Thread(() -> sendFile(selectedFile)).start();
		}
	}

	private void sendFile(File file) {
		try {
			Socket fileSocket = new Socket(ip, 9090);
			DataOutputStream fileOut = new DataOutputStream(fileSocket.getOutputStream());
			FileInputStream fileIn = new FileInputStream(file);
	
			fileOut.writeUTF(file.getName());
			fileOut.writeLong(file.length());
	
			byte[] buffer = new byte[4096];
			int bytesRead;
			while ((bytesRead = fileIn.read(buffer)) != -1) {
				fileOut.write(buffer, 0, bytesRead);
			}
	
			fileIn.close();
			fileOut.close();
			fileSocket.close();
	
			textArea.append("File sent successfully: " + file.getName() + "\n");
	
			out.writeUTF("WORDCOUNT:" + file.getName());
			out.flush();
			textArea.append("Processing file on server...\n");
	
			String response = in.readUTF();
			textArea.append("Response from Server: " + response + "\n");
	
		} catch (IOException e) {
			textArea.append("File upload failed: " + e.getMessage() + "\n");
		}
	}
	
    private void sendRequest() {
        try {
            String task = (String) taskSelector.getSelectedItem();
            String input = "";
            
            if ("SELECT A TASK".equals(task)) {
                textArea.append("Please select a task!\n");
                return;
            }
            else if ("SUBSTRING".equals(task)) {
                input = inputField1.getText() + "," + inputField2.getText();
            } 
            else if ("WORDCOUNT".equals(task)) {
                if (selectedFile == null) {
                    textArea.append("Please select a file!\n");
                    return;
                }
                input = selectedFile.getCanonicalPath();
                out.writeUTF("URGENT:WORDCOUNT:" + input); // Priority marking
                out.flush();
                textArea.append("Processing urgent file request...\n");
                return;
            } else {
                input = inputField1.getText();
            }

            String request = task + ":" + input;
            out.writeUTF(request);
            out.flush();
            textArea.append("Processing request: " + request + "\n");
            sendButton.setEnabled(false);
            
            String response = in.readUTF();
            textArea.append("Response from Server: " + response + "\n");
        } catch (IOException ex) {
            ex.printStackTrace();
        }
    }

    public static void main(String[] args) {
        new Client();
    }
    
}
