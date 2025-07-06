document.addEventListener('DOMContentLoaded', function() {
    const ticketContainer = document.getElementById('ticketContainer');
    const generatorContainer = document.getElementById('generatorContainer');
    const savedTicketsContainer = document.getElementById('savedTicketsContainer');
    const savedTicketsList = document.getElementById('savedTicketsList');
    const generateTicketButton = document.getElementById('generateTicketButton');
    const savedTicketsButton = document.getElementById('savedTicketsButton');
    const ticketViewContainer = document.createElement('div');
    ticketViewContainer.classList.add('ticket-view-container');
    const dateInput = document.getElementById('date');
    const priceInput = document.getElementById('price');
    const fromInput = document.getElementById('from');
    const toInput = document.getElementById('to');
    const trainTypeStandard = document.getElementById('trainTypeStandard');
    const trainTypeLastochka = document.getElementById('trainTypeLastochka');

    document.body.appendChild(ticketViewContainer);

    let savedTicketHTML = null;
    let ticketDetails = [];
    let selectedToStation = null;

    const pad = (number) => String(number).padStart(2, '0');

    function formatDate(dateObj) {
        const months = [
            'января', 'февраля', 'марта', 'апреля', 'мая', 'июня',
            'июля', 'августа', 'сентября', 'октября', 'ноября', 'декабря'
        ];
        const day = dateObj.getDate();
        const month = months[dateObj.getMonth()];
        return `${day} ${month}`;
    }

    function generateTicketName(fromStation, toStation, selectedDate, selectedTime) {
        const formattedDate = formatDate(new Date(selectedDate));
        return `От: ${fromStation}<br>До: ${toStation}<br>Дата: ${formattedDate} ${selectedTime}`;
    }

    function generateRandomTicketNumber() {
        let ticketNumber = "Билет № 36822";
        for (let i = 0; i < 7; i++) {
            ticketNumber += Math.floor(Math.random() * 10);
        }
        return ticketNumber;
    }

    function generateTicketHTML(fromStation, toStation, selectedDate, selectedTime, price, trainType) {
        const formattedDate = formatDate(new Date(selectedDate));
        const dateObj = new Date(selectedDate);
        const nextDayDate = new Date(dateObj);
        nextDayDate.setDate(dateObj.getDate() + 1);
        const formattedNextDay = formatDate(nextDayDate);
        const ticketNumber = generateRandomTicketNumber();
        const trainTypeText = trainType === 'lastochka' ? '(скорый поезд ласточка)' : '(обычный пригородный поезд)';

        return `
             <!DOCTYPE html>
             <html lang="ru">
             <head>
                 <meta charset="UTF-8">
                 <meta name="viewport" content="width=device-width, initial-scale=1.0">
                 <title>Билет</title>
                  <style>
                     body {
                         font-family: sans-serif;
                         margin: 0;
                         padding: 0;
                         background-color: #f9f9f9;
                         display: flex;
                         justify-content: center;
                         align-items: center;
                         min-height: 100vh;
                         user-select: none;
                         -webkit-user-select: none;
                         -moz-user-select: none;
                         -ms-user-select: none;
                     }

                     .ticket-container {
                         background-color: white;
                         border-radius: 10px;
                         width: 90%;
                         max-width: 400px;
                         padding: 20px;
                         box-shadow: 0 2px 5px rgba(0,0,0,0.1);
                         display: flex;
                         flex-direction: column;
                         min-height: 90vh;
                     }

                    header {
                         display: flex;
                         align-items: center;
                         justify-content: flex-start;
                         margin-bottom: 10px;
                     }

                     .back-button {
                       text-decoration: none;
                         margin-right: 10px;
                         display: flex;
                         align-items: center;
                       cursor: pointer;
                     }

                    .back-button img {
                         width: 42px;
                         height: 37px;
                    }

                     h1 {
                         font-size: 1.5em;
                         margin: 0;
                         font-weight: 500;
                         flex-grow: 1;
                    }

                   .route-container {
                        display: flex;
                         align-items: center;
                       margin-bottom: 5px;
                     justify-content: space-between;
                    }

                     .train-logo{
                         height: 50px;
                         width: 50px;
                    }

                    .separator {
                         height: 1px;
                         background-color: #ddd;
                         margin-bottom: 10px;
                    }

                     .ticket-info {
                         text-align: left;
                         flex-grow: 1;
                     }

                     .route {
                         margin: 0 0 5px 0;
                    }

                    .date {
                         font-size: 1.2em;
                         font-weight: bold;
                         margin: 0;
                    }

                     .valid-until {
                        color: #7f8c8d;
                        margin-bottom: 15px;
                    }

                     .barcode {
                         text-align: center;
                         margin-bottom: 15px;
                    }

                     .barcode-wrapper {
                        display: inline-block;
                     }

                     .barcode img {
                         width: 100%;
                         max-width: 280px;
                        height: auto;
                        perspective: 1000px;
                        transform-style: preserve-3d;
                         -webkit-user-drag: none;
                         -khtml-user-drag: none;
                         -moz-user-drag: none;
                         -o-user-drag: none;
                         pointer-events: none;
                     }

                    .barcode img.spin {
                         animation: singleFlip 1.4s ease-in-out;
                    }

                      @keyframes singleFlip {
                         0% { transform: rotateY(0deg); }
                         100% { transform: rotateY(360deg); }
                     }


                     footer {
                        display: flex;
                         justify-content: space-between;
                         align-items: center;
                         color: #444;
                         margin-top: auto;
                     }

                     .price {
                         font-weight: bold;
                         margin: 0;
                    }

                     .ticket-number {
                        font-size: 0.8em;
                         margin: 0;
                    }
                    </style>
                 </head>
                 <body>
                    <div class="ticket-container">
                         <header>
                            <a href="#" class="back-button" onclick="closeTicketView()">
                              <img src="back.jpg" alt="Назад">
                            </a>
                            <h1>Билет</h1>
                         </header>
                        <div class="separator"></div>
                       <section class="ticket-info">
                            <div class="route-container">
                               <p class="route" style="font-size: 1.2em; margin-bottom: 10px;">${fromStation} — ${toStation}</p>
                               <img src="train_logo.jpg" alt="Логотип поезда" class="train-logo">
                           </div>

                            <p class="date">${formattedDate}</p>
                             <p class="valid-until">Действует до 01:00 ${formattedNextDay}</p>
                            <div class="barcode">
                                 <div class="barcode-wrapper">
                                      <img id="barcodeImage" src="bar_code.svg" alt="Штрих-код">
                                  </div>
                             </div>
                            <p class="ticket-type">Полный, в одну сторону</p>
                             <p class="ticket-description">Билет на электричку стандарт ${trainTypeText}</p>
                        </section>
                           <footer>
                                <p class="price">${price} ₽</p>
                                 <p class="ticket-number" style="text-align: right;">${ticketNumber}</p>
                           </footer>
                    </div>
                    <script>


                     </script>
                 </body>
             </html>
            `;
    }

    function loadSavedTickets() {
        if (window.Android && window.Android.getSavedTickets) {
            const storedTickets = window.Android.getSavedTickets();
            if (storedTickets) {
                ticketDetails = JSON.parse(storedTickets);
                updateSavedTicketsList();
            }
        }
    }

    function saveTicketsToAndroid(tickets) {
        if (window.Android && window.Android.saveTickets) {
            window.Android.saveTickets(JSON.stringify(tickets));
        }
    }

    function setupAutocomplete(inputId, suggestionsId) {
        const input = document.getElementById(inputId);
        const suggestionsContainer = document.getElementById(suggestionsId);

        function filterStations(value, isFrom) {
            let stationsToSearch = [];
            const otherInput = isFrom ? toInput : fromInput;
            if (value.length > 0) {
                if (otherInput.value) {
                    let allowedGroups = [];
                    for (const groupName in stationsGroups) {
                        if (groupName !== "Все" && stationsGroups[groupName].includes(otherInput.value)) {
                            allowedGroups.push(groupName);
                        }
                    }
                    if (allowedGroups.length > 0) {
                        let combinedSuggestions = new Set();
                        allowedGroups.forEach(group => {
                            stationsGroups[group].forEach(station => {
                                const words = station.toLowerCase().split(/[\s()]+/);
                                if (words.some(word => word.startsWith(value))) {
                                    combinedSuggestions.add(station);
                                }
                            });
                        });
                        stationsToSearch = Array.from(combinedSuggestions);
                    } else {
                        stationsToSearch = stationsGroups["Все"].filter(station => {
                            const words = station.toLowerCase().split(/[\s()]+/);
                            return words.some(word => word.startsWith(value));
                        });
                    }
                } else {
                    stationsToSearch = stationsGroups["Все"].filter(station => {
                        const words = station.toLowerCase().split(/[\s()]+/);
                        return words.some(word => word.startsWith(value));
                    });
                }
            }
            return stationsToSearch;
        }

        function showSuggestions(value) {
            suggestionsContainer.innerHTML = '';
            const isFrom = inputId === "from";
            const stationsToSearch = filterStations(value, isFrom);

            stationsToSearch.forEach(station => {
                const li = document.createElement('li');
                li.textContent = station;
                li.addEventListener('click', function() {
                    input.value = station;
                    suggestionsContainer.innerHTML = '';
                    if (inputId === 'to') {
                        selectedToStation = station;
                    } else if (inputId === 'from') {
                        selectedToStation = null;
                    }
                });
                suggestionsContainer.appendChild(li);
            });
        }

        input.addEventListener('input', function() {
            showSuggestions(this.value.toLowerCase());
        });

        input.addEventListener('blur', function() {
            if (input.id === "to" && !input.value) {
                selectedToStation = null;
            }
        });
    }

    setupAutocomplete('from', 'fromSuggestions');
    setupAutocomplete('to', 'toSuggestions');

    document.getElementById('ticketForm').addEventListener('submit', function(event) {
        event.preventDefault();
        const fromStation = fromInput.value;
        const toStation = toInput.value;
        const selectedDate = dateInput.value;
        const currentDate = new Date();
        const hours = pad(currentDate.getHours());
        const minutes = pad(currentDate.getMinutes());
        const selectedTime = `${hours}:${minutes}`;
        const price = priceInput.value;
        const trainType = trainTypeStandard.checked ? 'standard' : 'lastochka';

        savedTicketHTML = generateTicketHTML(fromStation, toStation, selectedDate, selectedTime, price, trainType);
        const ticketName = generateTicketName(fromStation, toStation, selectedDate, selectedTime);
        ticketDetails.unshift({
            name: ticketName,
            html: savedTicketHTML,
            from: fromStation,
            to: toStation,
            date: selectedDate,
            time: selectedTime,
            price: price,
            trainType: trainType
        });

        updateSavedTicketsList();
        saveTicketsToAndroid(ticketDetails);
        generatorContainer.style.display = 'none';
        savedTicketsContainer.style.display = 'block';
    });

    function updateSavedTicketsList() {
        savedTicketsList.innerHTML = '';
        ticketDetails.forEach((ticket, index) => {
            const listItem = document.createElement('li');
            const button = document.createElement('span');
             button.innerHTML = `От: ${ticket.from} <br>До: ${ticket.to} <br> Тип: ${ticket.trainType === 'lastochka' ? 'Ласточка' : 'Обычный'} <br>Дата: ${formatDate(new Date(ticket.date))} ${ticket.time}`;
           button.classList.add('ticket-button')
            const refreshIcon = document.createElement('span');
            refreshIcon.innerHTML = '↻';
            refreshIcon.classList.add('refresh-icon');
            refreshIcon.addEventListener('click', function(event) {
                event.stopPropagation();
                updateTicketDate(index);
                showToast("Дата билета обновлена", 1000, "bottom")
            });

            const deleteIcon = document.createElement('span');
            deleteIcon.innerHTML = '✕';
            deleteIcon.classList.add('delete-icon');
            deleteIcon.addEventListener('click', function(event) {
                event.stopPropagation();
                deleteTicket(index)
            });

            button.appendChild(refreshIcon);
            button.appendChild(deleteIcon);
            button.addEventListener('click', () => showTicket(ticket.html));
            listItem.appendChild(button);
            savedTicketsList.appendChild(listItem);
        });
    }

    function updateTicketDate(index) {
        const currentDate = new Date();
        const hours = pad(currentDate.getHours());
        const minutes = pad(currentDate.getMinutes());
        const selectedDate = dateInput.value;
        const selectedTime = `${hours}:${minutes}`;
        const ticket = ticketDetails[index];
        const updatedTicketHTML = generateTicketHTML(ticket.from, ticket.to, selectedDate, selectedTime, ticket.price, ticket.trainType);
        ticketDetails[index] = {
            ...ticket,
            html: updatedTicketHTML,
            date: selectedDate,
            time: selectedTime,
            name: generateTicketName(ticket.from, ticket.to, selectedDate, selectedTime)
        };
        updateSavedTicketsList();
        saveTicketsToAndroid(ticketDetails);
    }

    function showToast(message, duration, position) {
        const toastContainer = document.createElement('div');
        toastContainer.classList.add('toast-message');
        toastContainer.textContent = message;
        if (position === "bottom") {
            toastContainer.style.top = "auto";
            toastContainer.style.bottom = "20%";
        }
        document.body.appendChild(toastContainer);
        setTimeout(() => {
            toastContainer.remove();
        }, duration);
    }

    function deleteTicket(index) {
        ticketDetails.splice(index, 1);
        updateSavedTicketsList();
        saveTicketsToAndroid(ticketDetails);
    }


    window.showTicket = function(ticketHTML) {
         ticketViewContainer.innerHTML = ticketHTML;
           const barcodeWrapper = ticketViewContainer.querySelector('.barcode-wrapper');
            const barcodeImage = ticketViewContainer.querySelector('#barcodeImage');

             if(barcodeWrapper && barcodeImage) {
                   barcodeWrapper.addEventListener('click', function() {
                         barcodeImage.classList.remove('spin');
                         void barcodeImage.offsetWidth;
                         barcodeImage.classList.add('spin');
                             barcodeImage.addEventListener('animationend', () => {
                                  barcodeImage.classList.remove('spin');
                               }, { once: true });
                  });
             }
        ticketViewContainer.style.display = 'flex';
         generatorContainer.style.display = 'none';
          savedTicketsContainer.style.display = 'none';
    };


     window.closeTicketView = function(){
         ticketViewContainer.innerHTML = '';
          ticketViewContainer.style.display = 'none';
         showGenerator()
     }
    window.goBackToList = function(){
          closeTicketView();
      }


    function setCurrentDate() {
        const currentDate = new Date();
        const year = currentDate.getFullYear();
        const month = pad(currentDate.getMonth() + 1);
        const day = pad(currentDate.getDate());
        dateInput.value = `${year}-${month}-${day}`;
    }

    function showGenerator() {
        generatorContainer.style.display = 'block';
        savedTicketsContainer.style.display = 'none';
         ticketViewContainer.style.display = 'none';
        setCurrentDate();
    }

    generateTicketButton.addEventListener('click', function() {
        showGenerator();
    });

    savedTicketsButton.addEventListener('click', function() {
        generatorContainer.style.display = 'none';
        savedTicketsContainer.style.display = 'block';
         ticketViewContainer.style.display = 'none';
    });

    showGenerator();
    savedTicketsContainer.style.display = 'none';
     ticketViewContainer.style.display = 'none';
    loadSavedTickets();
});